package io.github.seanlmccullough.localwearable.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.WearableApp
import io.github.seanlmccullough.localwearable.data.Ring
import io.github.seanlmccullough.localwearable.ui.compare.CompareRings
import io.github.seanlmccullough.localwearable.ui.ring.RingFinish
import io.github.seanlmccullough.localwearable.ui.ring.RingSize
import io.github.seanlmccullough.localwearable.ui.ring.shownFinish
import io.github.seanlmccullough.localwearable.ui.ring.size

/** @param page the open page, or null for the list */
@Composable
fun SettingsRoute(
    page: SettingsPage?,
    onOpen: (SettingsPage?) -> Unit,
    ring: Ring?,
    ringActions: @Composable ColumnScope.() -> Unit,
    shareLog: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = viewModel(),
) {
    val alertSettings by viewModel.alertSettings.collectAsStateWithLifecycle()
    val locationSettings by viewModel.locationSettings.collectAsStateWithLifecycle()
    val locationCount by viewModel.locationCount.collectAsStateWithLifecycle()
    val export by viewModel.export.collectAsStateWithLifecycle()
    val import by viewModel.import.collectAsStateWithLifecycle()
    val updates by viewModel.updates.collectAsStateWithLifecycle()
    val updateCheck by viewModel.updateCheck.collectAsStateWithLifecycle()
    val health by viewModel.health.collectAsStateWithLifecycle()
    val profile by viewModel.profile.collectAsStateWithLifecycle()
    val homeAssistant by viewModel.homeAssistant.collectAsStateWithLifecycle()
    val hasSecondRing by viewModel.hasSecondRing.collectAsStateWithLifecycle()
    val insights = (LocalContext.current.applicationContext as WearableApp).insightsSetting
    val insightsOn by insights.isOn.collectAsStateWithLifecycle()
    val insightsNotify by insights.notifies.collectAsStateWithLifecycle()
    val insightsReminds by insights.reminds.collectAsStateWithLifecycle()
    val appearanceSetting = (LocalContext.current.applicationContext as WearableApp).appearance
    val appearance by appearanceSetting.appearance.collectAsStateWithLifecycle()
    val isSharingEnergy by viewModel.isSharingEnergy.collectAsStateWithLifecycle()
    // Permissions can change in Android's own settings, so they are checked again on every visit.
    LifecycleResumeEffect(Unit) {
        viewModel.refreshHealth()
        onPauseOrDispose {}
    }
    BackHandler(enabled = page != null) { onOpen(null) }

    // Keyed, so that every page starts at its top.
    key(page) {
        Column(
            modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (page == null) {
                SettingsList(onOpen) {
                    when (it) {
                        SettingsPage.RING -> {
                            ring?.let { paired -> ringStatus(paired) }
                        }

                        SettingsPage.PROFILE -> {
                            stringResource(
                                if (profile?.profile ==
                                    null
                                ) {
                                    R.string.status_not_added
                                } else {
                                    R.string.status_added
                                },
                            )
                        }

                        SettingsPage.COMPARE -> {
                            onOrOff(hasSecondRing)
                        }

                        SettingsPage.ALERTS -> {
                            onOrOff(alertSettings.on.isNotEmpty())
                        }

                        SettingsPage.INSIGHTS -> {
                            onOrOff(insightsOn)
                        }

                        SettingsPage.APPEARANCE -> {
                            appearanceStatus(appearance)
                        }

                        SettingsPage.HEALTH_CONNECT -> {
                            onOrOff(health?.shared?.isNotEmpty() == true)
                        }

                        SettingsPage.HOME_ASSISTANT -> {
                            homeAssistantStatus(homeAssistant)
                        }

                        SettingsPage.LOCATION -> {
                            onOrOff(locationSettings.isOn)
                        }

                        SettingsPage.EXPORT -> {
                            stringResource(R.string.status_export)
                        }

                        SettingsPage.UPDATES -> {
                            updates.newer?.let { newer -> stringResource(R.string.update_available, newer) }
                                ?: stringResource(R.string.version, updates.installed)
                        }

                        SettingsPage.HELP -> {
                            stringResource(R.string.status_help)
                        }

                        SettingsPage.SOURCES -> {
                            stringResource(R.string.status_sources)
                        }

                        SettingsPage.LICENCES -> {
                            stringResource(R.string.status_licences)
                        }
                    }
                }
                return@Column
            }
            TextButton({ onOpen(null) }) { Text(stringResource(R.string.back_to_settings)) }
            Text(
                stringResource(page.title),
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.semantics { heading() },
            )
            when (page) {
                SettingsPage.RING -> {
                    ringActions()
                }

                SettingsPage.PROFILE -> {
                    profile?.let { ProfileForm(it.profile, viewModel::save) }
                }

                SettingsPage.COMPARE -> {
                    CompareRings()
                }

                SettingsPage.ALERTS -> {
                    AlertsSection(alertSettings, viewModel::areAlertsAllowed, viewModel::change)
                }

                SettingsPage.INSIGHTS -> {
                    InsightsSection(insightsOn, insights::set, insightsNotify, insights::setNotifies, insightsReminds, insights::setReminds)
                }

                SettingsPage.APPEARANCE -> {
                    AppearanceSection(appearance, appearanceSetting::set)
                }

                SettingsPage.HEALTH_CONNECT -> {
                    HealthSection(health, viewModel::refreshHealth)
                }

                SettingsPage.HOME_ASSISTANT -> {
                    HomeAssistantSection(homeAssistant, viewModel::connect, viewModel::disconnect) {
                        EnergySwitch(isSharingEnergy, profile?.profile != null, viewModel::shareEnergy)
                    }
                }

                SettingsPage.LOCATION -> {
                    LocationSection()
                }

                SettingsPage.EXPORT -> {
                    ExportSection(export, profile?.profile != null, locationCount > 0, viewModel::export)
                    HorizontalDivider()
                    ImportSection(import, viewModel::import)
                }

                SettingsPage.UPDATES -> {
                    UpdatesSection(updates, updateCheck, viewModel.downloadPage(), viewModel::checkDaily, viewModel::checkForUpdate)
                }

                SettingsPage.HELP -> {
                    HelpTopics()
                    shareLog()
                }

                SettingsPage.SOURCES -> {
                    SourcesSection()
                }

                SettingsPage.LICENCES -> {
                    LicencesSection()
                }
            }
        }
    }
}

@Composable
private fun SettingsList(
    onOpen: (SettingsPage) -> Unit,
    status: @Composable (SettingsPage) -> String?,
) {
    SettingsPage.entries.groupBy { it.group }.forEach { (group, pages) ->
        group.title?.let {
            Text(
                stringResource(it),
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 16.dp).semantics { heading() },
            )
        }
        Card(Modifier.fillMaxWidth()) {
            pages.forEachIndexed { i, page ->
                if (i > 0) HorizontalDivider()
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button) { onOpen(page) }.padding(16.dp)) {
                    Text(stringResource(page.title), style = MaterialTheme.typography.titleMedium)
                    status(page)?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
                }
            }
        }
    }
}

@Composable
private fun onOrOff(isOn: Boolean) = stringResource(if (isOn) R.string.status_on else R.string.status_off)

@Composable
private fun homeAssistantStatus(state: HomeAssistantState) =
    when {
        !state.isLoaded -> null
        state.address == null -> stringResource(R.string.status_not_connected)
        else -> state.error ?: stringResource(R.string.status_connected)
    }

@Composable
private fun ringStatus(ring: Ring): String {
    val size =
        when (ring.size) {
            RingSize.SMALL -> R.string.small
            RingSize.MEDIUM -> R.string.medium
            RingSize.LARGE -> R.string.large
        }
    val finish =
        when (ring.shownFinish) {
            RingFinish.SILVER -> R.string.silver
            RingFinish.BLACK -> R.string.black
            RingFinish.ROSE_GOLD -> if (ring.size == RingSize.SMALL) R.string.rose_gold else R.string.gold
        }
    return stringResource(R.string.status_ring, stringResource(size), stringResource(finish))
}
