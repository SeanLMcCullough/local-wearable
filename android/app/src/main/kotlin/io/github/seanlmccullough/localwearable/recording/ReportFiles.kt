package io.github.seanlmccullough.localwearable.recording

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.TimeSpan
import io.github.seanlmccullough.localwearable.overview.Stage
import io.github.seanlmccullough.localwearable.ui.history.Axis
import io.github.seanlmccullough.localwearable.ui.recording.LoadedReport
import io.github.seanlmccullough.localwearable.ui.recording.span
import io.github.seanlmccullough.localwearable.ui.recording.title
import java.io.OutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Every second that has a reading. */
fun writeCsv(
    minutes: List<RecordingMinute>,
    zone: ZoneId,
    output: OutputStream,
) {
    val heartRate = minutes.samples(Metric.HEART_RATE).associate { it.at to it.value }
    val oxygen = minutes.samples(Metric.BLOOD_OXYGEN).associate { it.at to it.value }
    val local = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx", Locale.ROOT)
    output.bufferedWriter().use { csv ->
        csv.write("time_utc,time_local,heart_rate_bpm,blood_oxygen_percent\n")
        for (at in (heartRate.keys + oxygen.keys).sorted()) {
            val instant = Instant.ofEpochSecond(at)
            csv.write("$instant,${local.format(instant.atZone(zone))},${heartRate[at] ?: ""},${oxygen[at] ?: ""}\n")
        }
    }
}

/** One A4 page with the same facts as the screen, to print or show to someone. */
fun writePdf(
    context: Context,
    loaded: LoadedReport,
    output: OutputStream,
) {
    val document = PdfDocument()
    val page = document.startPage(PdfDocument.PageInfo.Builder(WIDTH, HEIGHT, 1).create())
    ReportPage(context, page.canvas).draw(loaded)
    document.finishPage(page)
    document.writeTo(output)
    document.close()
}

/** A4 at 72 dots an inch. */
private const val WIDTH = 595
private const val HEIGHT = 842
private const val MARGIN = 42f

private class ReportPage(
    private val context: Context,
    private val canvas: Canvas,
) {
    private val ink = Color.rgb(20, 20, 24)
    private val faint = Color.rgb(205, 207, 214)
    private val blue = Color.rgb(60, 80, 140)
    private val time = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withZone(ZoneId.systemDefault())
    private var y = MARGIN

    private fun text(
        value: String,
        size: Float = 10f,
        isBold: Boolean = false,
        after: Float = 4f,
    ) {
        val paint =
            TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = ink
                textSize = size
                typeface = if (isBold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            }
        val layout =
            StaticLayout.Builder
                .obtain(value, 0, value.length, paint, (WIDTH - 2 * MARGIN).toInt())
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .build()
        canvas.save()
        canvas.translate(MARGIN, y)
        layout.draw(canvas)
        canvas.restore()
        y += layout.height + after
    }

    private fun string(
        id: Int,
        vararg values: Any,
    ) = if (values.isEmpty()) context.getString(id) else context.getString(id, *values)

    private fun heading(id: Int) {
        y += 6
        text(string(id), size = 12f, isBold = true)
    }

    fun draw(loaded: LoadedReport) {
        val (recording, report, night) = loaded
        val span = recording.span
        text(string(R.string.sleep_recording), size = 18f, isBold = true)
        text(span.title(), after = 8f)
        text(string(R.string.not_medical), after = 4f)
        text(string(R.string.pdf_source))

        heading(R.string.how_complete)
        val lost = context.resources.getQuantityString(R.plurals.times_lost, recording.drops, recording.drops)
        text("${string(R.string.percent, report.complete)} · ${string(R.string.pdf_gap, report.longestGap)} · $lost")

        heading(R.string.blood_oxygen)
        val oxygen = report.oxygenSummary
        if (oxygen == null) {
            text(string(R.string.no_data))
        } else {
            val repeated = oxygen.lowestTwice?.let { " ${string(R.string.lowest_twice, it)}" }.orEmpty()
            val count = context.resources.getQuantityString(R.plurals.from_readings, oxygen.count, oxygen.count)
            text("${string(R.string.oxygen_summary, oxygen.typical, oxygen.lowest)}. $count$repeated")
            val shares = oxygen.shares
            text(
                listOf(R.string.level_95 to shares.from95, R.string.level_90 to shares.from90, R.string.level_below to shares.below90)
                    .joinToString(" · ") { (label, share) -> string(R.string.level_share, string(label), share * 100) },
            )
            chart(Axis.percent(oxygen.lowest), span, report) { x, level ->
                for (sample in report.oxygen) canvas.drawCircle(x(sample.at), level(sample.value), 1.4f, fill(blue))
            }
        }

        heading(R.string.heart_rate)
        val heartRate = report.heartRateSummary
        if (heartRate == null) {
            text(string(R.string.no_data))
        } else {
            val rises = context.resources.getQuantityString(R.plurals.rises, heartRate.rises, heartRate.rises)
            val doubtful = if (heartRate.doubtful > 0) " ${string(R.string.doubtful_note, heartRate.doubtful)}" else ""
            val fromRing = report.ringHeartRate
            val filled = if (fromRing.isEmpty()) "" else " ${string(R.string.ring_log_note)}"
            text("${string(R.string.night_heart_rate, heartRate.typical, heartRate.lowest)}. $rises$doubtful$filled")
            val values = report.heartRateByMinute
            val all = (values + fromRing).map { it.value }
            chart(Axis.around(all.min(), all.max()), span, report) { x, level ->
                for (sample in fromRing) canvas.drawCircle(x(sample.at), level(sample.value), 1.4f, fill(blue))
                val (doubtfulOnes, rest) = values.partition { it.at in report.doubtfulMinutes }
                for (minute in doubtfulOnes) canvas.drawCircle(x(minute.at), level(minute.value), 1.2f, fill(faint))
                rest.zipWithNext { a, b ->
                    if (b.at - a.at <= 180) canvas.drawLine(x(a.at), level(a.value), x(b.at), level(b.value), line(blue, 1.2f))
                }
            }
        }

        if (night != null) {
            heading(R.string.sleep)
            text("${minutes(night.minutesAsleep)}, ${clock(night.from)} – ${clock(night.until)}. ${string(R.string.sleep_note)}")
            for (stage in listOf(
                Stage.AWAKE to R.string.stage_awake,
                Stage.LIGHT to R.string.stage_light,
                Stage.DEEP to R.string.stage_deep,
            )) {
                canvas.drawText(string(stage.second), MARGIN, y + 9, label())
                for (run in night.runs.filter { it.stage == stage.first }) {
                    canvas.drawRect(position(run.from, span), y + 2, position(run.until, span), y + 10, fill(blue))
                }
                y += 14
            }
        }
        if (recording.note.isNotBlank()) {
            heading(R.string.note)
            text(recording.note.take(400))
        }
    }

    private fun minutes(count: Int) =
        if (count % 60 == 0) string(R.string.hours, count / 60) else string(R.string.hours_minutes, count / 60, count % 60)

    private fun clock(at: Long) = time.format(Instant.ofEpochSecond(at))

    private fun position(
        at: Long,
        span: TimeSpan,
    ) = LEFT + (at - span.from).toFloat() / (span.until - span.from) * (WIDTH - MARGIN - LEFT)

    private fun chart(
        axis: Axis,
        span: TimeSpan,
        report: SleepReport,
        draw: (x: (Long) -> Float, level: (Int) -> Float) -> Unit,
    ) {
        val top = y + 4
        val bottom = top + CHART
        for (gap in report.gaps) {
            canvas.drawRect(position(gap.from, span), top, position(gap.until, span), bottom, fill(Color.rgb(235, 236, 240)))
        }
        for (tick in axis.ticks) {
            val at = bottom - axis.fraction(tick) * CHART
            canvas.drawLine(LEFT, at, WIDTH - MARGIN, at, line(faint, 0.6f))
            canvas.drawText(tick.toString(), MARGIN, at + 3, label())
        }
        draw({ position(it, span) }, { bottom - axis.fraction(it) * CHART })
        canvas.drawText(clock(span.from), LEFT, bottom + 11, label())
        val end = clock(span.until)
        canvas.drawText(end, WIDTH - MARGIN - label().measureText(end), bottom + 11, label())
        y = bottom + 18
    }

    private fun fill(shade: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = shade }

    private fun line(
        shade: Int,
        width: Float,
    ) = fill(shade).apply { strokeWidth = width }

    private fun label() = fill(ink).apply { textSize = 8f }

    private companion object {
        const val LEFT = MARGIN + 34
        const val CHART = 110f
    }
}
