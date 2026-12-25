package io.github.seanlmccullough.localwearable.ui.settings

import io.github.seanlmccullough.localwearable.R

/** In the order someone would set things up. */
enum class SettingsPage(
    val title: Int,
    internal val group: Group,
) {
    RING(R.string.ring, Group.YOU),
    PROFILE(R.string.profile, Group.YOU),
    COMPARE(R.string.compare_rings, Group.YOU),
    ALERTS(R.string.alerts, Group.YOU),
    INSIGHTS(R.string.insights, Group.YOU),
    APPEARANCE(R.string.appearance, Group.YOU),
    HEALTH_CONNECT(R.string.health_connect, Group.SHARE),
    HOME_ASSISTANT(R.string.home_assistant, Group.SHARE),
    LOCATION(R.string.location, Group.DATA),
    EXPORT(R.string.export_title, Group.DATA),
    UPDATES(R.string.updates, Group.HELP),
    HELP(R.string.help, Group.HELP),
    SOURCES(R.string.sources, Group.HELP),
    LICENCES(R.string.licences, Group.HELP),
    ;

    internal enum class Group(
        /** Null for a group that needs no heading. */
        val title: Int?,
    ) {
        YOU(R.string.group_you),
        SHARE(R.string.group_connect),
        DATA(R.string.group_data),
        HELP(R.string.group_about),
    }
}
