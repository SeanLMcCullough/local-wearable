package io.github.seanlmccullough.localwearable.insights

import android.content.Context
import android.content.Intent
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.alerts.notify
import io.github.seanlmccullough.localwearable.data.Metric
import io.github.seanlmccullough.localwearable.data.WearableDao
import io.github.seanlmccullough.localwearable.energy.Sex
import io.github.seanlmccullough.localwearable.ui.MainActivity
import io.github.seanlmccullough.localwearable.ui.OPEN_CHECK_IN
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** After a sync, tells the wearer once a day if a night was unusual for them, when they asked to know. */
suspend fun checkUnusual(
    context: Context,
    dao: WearableDao,
    setting: InsightsSetting,
) {
    if (!setting.isOn.value || !(setting.notifies.value || setting.reminds.value)) return
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    if (setting.notifiedOn() == today && (setting.remindedOn() == today || !setting.reminds.value)) return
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
            dao.checkIns(today.minusDays(Tuning.USUAL_DAYS + 2L).toEpochDay()).associateBy { it.day },
        ).on(today, Instant.now())
    remindToCheckIn(context, setting, insights, today)
    if (!setting.notifies.value || setting.notifiedOn() == today || insights.notes.isEmpty()) return
    val title = context.getString(R.string.unusual_title)
    // The details stay in the app, so a locked phone shows nothing about the wearer's health.
    val isShown =
        context.notify(
            "unusual",
            title,
            NOTICE_ID,
            title,
            context.getString(R.string.unusual_notification),
            Intent(context, MainActivity::class.java),
        )
    // Counted only once shown, so notifications turned off for now don't use up the day.
    if (isShown) setting.setNotifiedOn(today)
}

private const val NOTICE_ID = 100

/** While the app learns someone's normal, a morning nudge to check in, if they asked for one. */
private fun remindToCheckIn(
    context: Context,
    setting: InsightsSetting,
    insights: DayInsights,
    today: LocalDate,
) {
    val isMorning =
        java.time.LocalTime
            .now()
            .hour >= Tuning.CheckIns.REMIND_FROM_HOUR
    if (!setting.reminds.value || !insights.isLearning || insights.hasCheckedIn || !isMorning || setting.remindedOn() == today) return
    val opens = Intent(context, MainActivity::class.java).putExtra(OPEN_CHECK_IN, true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
    val isShown =
        context.notify(
            "check_in",
            context.getString(R.string.check_in_channel),
            REMINDER_ID,
            context.getString(R.string.check_in_reminder_title),
            context.getString(R.string.check_in_reminder_text),
            opens,
        )
    if (isShown) setting.setRemindedOn(today)
}

private const val REMINDER_ID = 101
