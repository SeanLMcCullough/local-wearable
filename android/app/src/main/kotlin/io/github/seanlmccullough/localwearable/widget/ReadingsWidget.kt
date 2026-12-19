package io.github.seanlmccullough.localwearable.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.view.View
import android.widget.RemoteViews
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.ui.MainActivity
import io.github.seanlmccullough.localwearable.ui.formatTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * The newest readings on the home screen. Redrawn after each sync, and by Android every half hour,
 * which starts the step count again soon after midnight.
 */
class ReadingsWidget : AppWidgetProvider() {
    override fun onUpdate(
        context: Context,
        manager: AppWidgetManager,
        ids: IntArray,
    ) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                refresh(context)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        suspend fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, ReadingsWidget::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, draw(context))
        }

        private suspend fun draw(context: Context): RemoteViews {
            val dao = (context.applicationContext as WearableApp).dao
            val ring = dao.ring()
            val heartRate = if (ring == null) null else dao.latest(Metric.HEART_RATE)
            val midnight = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toEpochSecond()
            // Nothing since midnight means the ring wasn't worn, not that nobody walked.
            val wasWorn = heartRate != null && heartRate.at >= midnight
            val steps = if (ring == null) null else dao.total(Metric.STEPS, midnight).takeIf { it > 0 || wasWorn }
            val nothing = context.getString(R.string.widget_nothing)
            val open =
                PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)

            fun views(layout: Int) =
                RemoteViews(context.packageName, layout).apply {
                    setOnClickPendingIntent(R.id.widget, open)
                    setTextViewText(R.id.heart_rate, heartRate?.value?.toString() ?: nothing)
                    setTextViewText(R.id.heart_rate_time, heartRate?.let { formatTime(it.at) }.orEmpty())
                    setTextViewText(R.id.steps, steps?.let { "%,d".format(it) } ?: nothing)
                }

            // One row of a home screen is too short for the sync time.
            fun wide(isTall: Boolean) =
                views(R.layout.widget_wide).apply {
                    setViewVisibility(R.id.synced, if (isTall) View.VISIBLE else View.GONE)
                    setTextViewText(R.id.battery, ring?.batteryPercent?.let { context.getString(R.string.percent, it) } ?: nothing)
                    val synced = ring?.lastSyncedAt?.let { context.getString(R.string.widget_synced, formatTime(it)) }
                    setTextViewText(
                        R.id.synced,
                        synced ?: context.getString(if (ring == null) R.string.widget_no_ring else R.string.never_synced),
                    )
                }
            return RemoteViews(
                mapOf(
                    SizeF(110f, 50f) to views(R.layout.widget_small),
                    SizeF(250f, 50f) to wide(isTall = false),
                    SizeF(250f, 130f) to wide(isTall = true),
                ),
            )
        }
    }
}
