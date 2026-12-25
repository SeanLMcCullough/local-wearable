package io.github.seanlmccullough.localwearable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryScrollableTabRow
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.seanlmccullough.localwearable.R
import io.github.seanlmccullough.localwearable.data.CheckIn
import io.github.seanlmccullough.localwearable.ui.history.HistoryRoute
import io.github.seanlmccullough.localwearable.ui.history.Span
import io.github.seanlmccullough.localwearable.ui.history.historyViewModel
import io.github.seanlmccullough.localwearable.ui.insights.CheckInResult
import io.github.seanlmccullough.localwearable.ui.insights.CheckInSheet
import io.github.seanlmccullough.localwearable.ui.insights.InsightDetail
import io.github.seanlmccullough.localwearable.ui.insights.InsightsViewModel
import io.github.seanlmccullough.localwearable.ui.insights.PeriodSummary
import io.github.seanlmccullough.localwearable.ui.insights.ScoreKind
import io.github.seanlmccullough.localwearable.ui.insights.TodayInsights
import io.github.seanlmccullough.localwearable.ui.recording.RecordingCard
import io.github.seanlmccullough.localwearable.ui.recording.RecordingPage
import io.github.seanlmccullough.localwearable.ui.recording.RecordingRoute
import io.github.seanlmccullough.localwearable.ui.recording.RecordingViewModel
import io.github.seanlmccullough.localwearable.ui.settings.SettingsPage
import io.github.seanlmccullough.localwearable.ui.settings.SettingsRoute
import kotlinx.coroutines.launch

private enum class Page(
    val title: Int,
) {
    TODAY(R.string.today),
    HISTORY(R.string.history),
    SETTINGS(R.string.settings),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppScreen(
    viewModel: TodayViewModel = viewModel(),
    opensCheckIn: Boolean = false,
    onCheckInOpened: () -> Unit = {},
) {
    val today by viewModel.today.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(Page.TODAY) }
    var settingsPage by rememberSaveable { mutableStateOf<SettingsPage?>(null) }
    val recordings: RecordingViewModel = viewModel()
    val history = historyViewModel()
    val insights: InsightsViewModel = viewModel()
    val dayInsights by insights.today.collectAsStateWithLifecycle()
    val isInsightsOn by insights.isOn.collectAsStateWithLifecycle()
    var insightPage by rememberSaveable { mutableStateOf<ScoreKind?>(null) }
    var isCheckingIn by rememberSaveable { mutableStateOf(false) }
    var checkInResult by remember { mutableStateOf<CheckInResult?>(null) }
    // Today's answers so far, loaded each time the sheet opens, so any pencil edits the same check-in.
    var earlierCheckIn by remember { mutableStateOf<CheckIn?>(null) }
    var isCheckInLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(isCheckingIn) {
        isCheckInLoaded = false
        if (isCheckingIn) {
            earlierCheckIn = insights.todayCheckIn()
            isCheckInLoaded = true
        }
    }
    val scope = rememberCoroutineScope()
    // A tapped reminder opens the check-in on Today.
    LaunchedEffect(opensCheckIn) {
        if (opensCheckIn) {
            page = Page.TODAY
            isCheckingIn = true
            onCheckInOpened()
        }
    }
    if (isCheckingIn && isCheckInLoaded) {
        CheckInSheet(
            earlier = earlierCheckIn,
            result = checkInResult,
            onSave = { answers, tags -> scope.launch { checkInResult = insights.saveCheckIn(answers, tags) } },
            onClose = {
                isCheckingIn = false
                checkInResult = null
            },
        )
    }
    val openProfile = {
        insightPage = null
        page = Page.SETTINGS
        settingsPage = SettingsPage.PROFILE
    }
    var savedRecordingPage by rememberSaveable { mutableLongStateOf(RecordingPage.toSaved(null)) }
    val recordingPage = RecordingPage.fromSaved(savedRecordingPage)
    val openRecording = { page: RecordingPage? -> savedRecordingPage = RecordingPage.toSaved(page) }
    // Without a ring there are no tabs, so only the welcome screen makes sense.
    val hasNoRing = today?.let { it.ring == null } == true
    LaunchedEffect(hasNoRing) {
        if (hasNoRing) {
            page = Page.TODAY
            settingsPage = null
            openRecording(null)
        }
    }
    Scaffold(
        topBar = {
            if (today?.ring != null) {
                val tabs =
                    @Composable {
                        Page.entries.forEach {
                            Tab(
                                selected = page == it,
                                onClick = {
                                    page = it
                                    settingsPage = null
                                    insightPage = null
                                    openRecording(null)
                                },
                                text = { Text(stringResource(it.title)) },
                                unselectedContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                // Large text doesn't fit side by side, so let it scroll instead of breaking words.
                if (LocalDensity.current.fontScale > 1.3f) {
                    PrimaryScrollableTabRow(page.ordinal, Modifier.statusBarsPadding(), edgePadding = 0.dp) { tabs() }
                } else {
                    PrimaryTabRow(page.ordinal, Modifier.statusBarsPadding()) { tabs() }
                }
            }
        },
    ) { insets ->
        val modifier = Modifier.padding(insets)
        when (if (hasNoRing) Page.TODAY else page) {
            Page.TODAY -> {
                val shown = dayInsights
                val kind = insightPage
                if (kind != null && shown != null && !hasNoRing) {
                    BackHandler { insightPage = null }
                    InsightDetail(kind, shown, onBack = { insightPage = null }, onAddProfile = openProfile, modifier = modifier)
                    return@Scaffold
                }
                if (recordingPage != null && !hasNoRing) {
                    RecordingRoute(recordingPage, openRecording, today?.ring, recordings, modifier)
                    return@Scaffold
                }
                TodayRoute(
                    viewModel,
                    onAddProfile = {
                        page = Page.SETTINGS
                        settingsPage = SettingsPage.PROFILE
                    },
                    // A night is best seen minute by minute, and the rest against other days.
                    onOpenDay = {
                        history.showLatest(Span.DAY)
                        page = Page.HISTORY
                    },
                    onOpenTrends = {
                        history.showLatest(Span.WEEK)
                        page = Page.HISTORY
                    },
                    recordings = { RecordingCard(recordings, openRecording) },
                    modifier = modifier,
                    insights = {
                        if (isInsightsOn) {
                            TodayInsights(
                                dayInsights,
                                onOpen = { kind -> insightPage = kind },
                                onAddProfile = openProfile,
                                onOpenNight = {
                                    history.showLatest(Span.DAY)
                                    page = Page.HISTORY
                                },
                                onCheckIn = { isCheckingIn = true },
                            )
                        }
                    },
                )
            }

            Page.HISTORY -> {
                HistoryRoute(modifier) { span, last ->
                    // Keyed, so another period starts empty instead of showing the last one's scores.
                    if (isInsightsOn) {
                        key(span, last) {
                            val period by remember {
                                insights.period(
                                    last.minusDays(span.days - 1),
                                    last,
                                )
                            }.collectAsStateWithLifecycle(null)
                            PeriodSummary(period, if (span == Span.DAY) R.string.scores_for_day else R.string.scores_on_average)
                        }
                    }
                }
            }

            Page.SETTINGS -> {
                SettingsRoute(
                    page = settingsPage,
                    onOpen = { settingsPage = it },
                    ring = today?.ring,
                    ringActions = { RingActions(viewModel, R.string.change_ring, canRemove = true) },
                    shareLog = { ShareLogButton(viewModel) },
                    modifier = modifier,
                )
            }
        }
    }
}
