package io.github.seanlmccullough.localwearable.export

import io.github.seanlmccullough.localwearable.data.CheckIn
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.Reading
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.location.LocationPoint
import java.io.OutputStream
import java.io.Writer
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Where an export reads from. Times are UTC epoch seconds, and ends are not included. */
interface ExportSource {
    suspend fun rings(): List<Ring>

    /** The next [limit] readings in order of time then ring, following [after]. */
    suspend fun page(
        metric: Metric,
        from: Long,
        until: Long,
        after: Reading?,
        limit: Int,
    ): List<Reading>

    /** Estimated active energy in kcal for each minute (epoch seconds / 60), or null without a profile. */
    suspend fun activeEnergy(
        from: Long,
        until: Long,
    ): Map<Long, Double>?

    /** Check-ins from [fromDay], days since 1970, oldest first. */
    suspend fun checkIns(fromDay: Long): List<CheckIn> = emptyList()

    /** The next [limit] points in order of time, later than [after]. */
    suspend fun locations(
        from: Long,
        until: Long,
        after: Long,
        limit: Int,
    ): List<LocationPoint>
}

/** Days in the person's time zone, both included. */
data class DateRange(
    val first: LocalDate,
    val last: LocalDate,
)

/** Writes a ZIP of CSV files. Reads a page at a time, so years of readings need little memory. */
class Export(
    private val source: ExportSource,
    private val zone: ZoneId,
    private val dates: DateRange?,
    private val includeEnergy: Boolean,
    private val includeLocation: Boolean,
) {
    private val from = dates?.first?.atStartOfDay(zone)?.toEpochSecond() ?: 0
    private val until =
        dates
            ?.last
            ?.plusDays(1)
            ?.atStartOfDay(zone)
            ?.toEpochSecond() ?: Long.MAX_VALUE

    /** Returns how many readings were written. */
    suspend fun writeTo(output: OutputStream): Int {
        val rings = source.rings().associate { it.id to label(it) }
        var count = 0
        ZipOutputStream(output).use { zip ->
            val writer = zip.writer()

            /** Entries share one writer, so it is flushed but never closed in between. */
            suspend fun file(
                name: String,
                write: suspend (Writer) -> Unit,
            ) {
                zip.putNextEntry(ZipEntry(name))
                write(writer)
                writer.flush()
                zip.closeEntry()
            }
            file("README.txt") { it.write(README) }
            var days: ClosedRange<LocalDate>? = null
            for ((metric, details) in FILES) {
                file("${details.name}.csv") { csv ->
                    csv.write("time_utc,time_local,${details.column},ring\n")
                    var last: Reading? = null
                    while (true) {
                        val page = source.page(metric, from, until, last, PAGE)
                        for (reading in page) {
                            csv.write("${times(reading.at)},${reading.value},${rings[reading.ring].orEmpty()}\n")
                        }
                        if (page.isNotEmpty()) days = widen(days, page.first(), page.last())
                        count += page.size
                        last = page.lastOrNull() ?: break
                    }
                }
            }
            if (includeEnergy) file("active_energy_estimate.csv") { writeEnergy(it, days) }
            file("check_ins.csv") { writeCheckIns(it) }
            if (includeLocation) {
                file("location.csv") { writeLocationCsv(it) }
                file("location.gpx") { writeGpx(it) }
            }
        }
        return count
    }

    private suspend fun writeCheckIns(csv: Writer) {
        csv.write("date,time_utc,refreshing,energy,calm,comfort,capable,tags,readiness,sleep,activity\n")
        for (c in source.checkIns(from / 86_400 - 1)) {
            val date = LocalDate.ofEpochDay(c.day)
            if (date.startSeconds() < from || date.startSeconds() >= until) continue
            val time = Instant.ofEpochSecond(c.at).toString()
            csv.write("$date,$time,${c.refreshing},${c.energy},${c.calm},${c.comfort},${c.capable},${c.tags.replace(',', ' ')},")
            csv.write("${c.readiness ?: ""},${c.sleep ?: ""},${c.activity ?: ""}\n")
        }
    }

    /** One local day at a time, because a workout's readings have to be looked at together. */
    private suspend fun writeEnergy(
        csv: Writer,
        days: ClosedRange<LocalDate>?,
    ) {
        csv.write("time_utc,time_local,kcal\n")
        var day = days?.start ?: return
        while (day <= days.endInclusive) {
            val energy = source.activeEnergy(day.startSeconds(), day.plusDays(1).startSeconds()) ?: return
            for ((minute, kcal) in energy.toSortedMap()) {
                if (kcal > 0) csv.write("${times(minute * 60)},${decimal(kcal, 2)}\n")
            }
            day = day.plusDays(1)
        }
    }

    private suspend fun forEachLocation(use: (LocationPoint) -> Unit) {
        var after = -1L
        while (true) {
            val page = source.locations(from, until, after, PAGE)
            page.forEach(use)
            after = page.lastOrNull()?.at ?: return
        }
    }

    private suspend fun writeLocationCsv(csv: Writer) {
        csv.write("time_utc,time_local,latitude,longitude,accuracy_m,altitude_m\n")
        forEachLocation {
            val altitude = it.altitudeMetres?.let { metres -> decimal(metres, 1) }.orEmpty()
            csv.write(
                "${times(
                    it.at,
                )},${decimal(it.latitude, 6)},${decimal(it.longitude, 6)},${decimal(it.accuracyMetres.toDouble(), 1)},$altitude\n",
            )
        }
    }

    /** Separate waypoints, not a track: a line between points 15 minutes apart would invent a route. */
    private suspend fun writeGpx(gpx: Writer) {
        gpx.write("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n")
        gpx.write("<gpx version=\"1.1\" creator=\"Local Wearable\" xmlns=\"http://www.topografix.com/GPX/1/1\">\n")
        forEachLocation {
            gpx.write("<wpt lat=\"${decimal(it.latitude, 6)}\" lon=\"${decimal(it.longitude, 6)}\">")
            it.altitudeMetres?.let { metres -> gpx.write("<ele>${decimal(metres, 1)}</ele>") }
            gpx.write("<time>${Instant.ofEpochSecond(it.at)}</time></wpt>\n")
        }
        gpx.write("</gpx>\n")
    }

    /** Always with a point, whatever the phone's language. */
    private fun decimal(
        value: Double,
        places: Int,
    ) = "%.${places}f".format(Locale.ROOT, value)

    private fun widen(
        days: ClosedRange<LocalDate>?,
        first: Reading,
        last: Reading,
    ): ClosedRange<LocalDate> {
        val start = localDate(first.at)
        val end = localDate(last.at)
        return if (days == null) start..end else minOf(days.start, start)..maxOf(days.endInclusive, end)
    }

    private fun localDate(at: Long) = Instant.ofEpochSecond(at).atZone(zone).toLocalDate()

    private fun LocalDate.startSeconds() = atStartOfDay(zone).toEpochSecond()

    private fun times(at: Long): String {
        val instant = Instant.ofEpochSecond(at)
        return "$instant,${LOCAL_TIME.format(instant.atZone(zone))}"
    }

    /** Unnamed rings are stored under their Bluetooth address, which identifies a person. */
    private fun label(ring: Ring): String {
        val model = if (ring.name.equals(ring.address, ignoreCase = true)) "ring" else ring.name.replace(Regex("[^A-Za-z0-9 _-]"), "")
        return "$model #${ring.id}"
    }

    internal class FileDetails(
        val name: String,
        val column: String,
    )

    internal companion object {
        private const val PAGE = 2000
        private val LOCAL_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ssxxx", Locale.ROOT)
        val FILES =
            mapOf(
                Metric.HEART_RATE to FileDetails("heart_rate", "bpm"),
                Metric.STEPS to FileDetails("steps", "steps"),
                Metric.BLOOD_OXYGEN to FileDetails("blood_oxygen", "percent"),
                Metric.SLEEP_STAGE to FileDetails("sleep_stages", "code"),
            )
        private val README =
            """
            Local Wearable export

            Every file is plain CSV with a header row.

            time_utc     When the reading was taken, in UTC.
            time_local   The same moment in the time zone your phone was in when you exported.
                         The end shows the offset from UTC, so daylight saving changes are clear.
            ring         The ring's model, and a number to tell your rings apart.

            heart_rate.csv      bpm, every few minutes.
            steps.csv           Steps in the minute that starts at the given time. Minutes
                                without steps are left out.
            blood_oxygen.csv    Percent, only when you measured it.
            sleep_stages.csv    The ring's own guess for each minute: 40 is light and 99 is deep.
                                Minutes it left out during a night are when you were up.

            active_energy_estimate.csv is only there if you asked for it. It is this app's rough
            estimate of energy used above resting, in kcal for each minute, based on the profile
            you had when you exported.

            check_ins.csv has your morning check-ins, as answered. Each answer is 1 to 5, worst
            first: refreshing sleep (not at all to very), energy (none to plenty), calm (very tense
            to not at all), comfort (very sore to not at all), and capable, how well you could
            handle a demanding day (not at all to very well). tags are what you ticked. readiness,
            sleep and activity are the scores the app showed that morning.

            location.csv and location.gpx are only there if you asked for them. They show where
            your phone was, about every 15 minutes, and so reveal places such as your home.
            accuracy_m is how far off a point may be. The GPX file opens in map programs.

            This data comes from a consumer ring, not a medical device.
            """.trimIndent() + "\n"
    }
}
