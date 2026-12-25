package io.github.seanlmccullough.localwearable.insights

import android.content.Context
import android.content.Intent
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.alerts.notify
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.WearableDao
import io.github.seanlmccullough.localwearable.energy.Sex
import io.github.seanlmccullough.localwearable.ui.MainActivity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** After a sync, tells the wearer once a day if a night was unusual for them, when they asked to know. */
suspend fun checkUnusual(
    context: Context,
    dao: WearableDao,
    setting: InsightsSetting,
) {
    if (!setting.isOn.value || !setting.notifies.value) return
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    if (setting.notifiedOn() == today) return
    val from = today.minusDays(Tuning.USUAL_DAYS + 2L).atStartOfDay(zone).toEpochSecond()
    val until = Instant.now().epochSecond + 1
    val profile = dao.profile()
    val insights =
        Insights(
            Readings(
                dao.readings(Metric.HEART_RATE, from, until),
                dao.readings(Metric.STEPS, from, until),
                dao.readings(Metric.SLEEP_STAGE, from, until),
                dao.readings(Metric.BLOOD_OXYGEN, from, until),
                zone,
            ),
            profile?.sex?.takeIf { it != Sex.UNSPECIFIED },
            profile?.let { today.year - it.birthYear },
        ).on(today, Instant.now())
    if (insights.notes.isEmpty()) return
    setting.setNotifiedOn(today)
    val title = context.getString(R.string.unusual_title)
    // The details stay in the app, so a locked phone shows nothing about the wearer's health.
    context.notify(
        "unusual",
        title,
        NOTICE_ID,
        title,
        context.getString(R.string.unusual_notification),
        Intent(context, MainActivity::class.java),
    )
}

private const val NOTICE_ID = 100
