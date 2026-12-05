package uk.makemydaylondon.mmd.ui.dayplan

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Badge
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.makemydaylondon.mmd.R
import uk.makemydaylondon.mmd.data.model.PlannedEvent
import uk.makemydaylondon.mmd.data.model.PlannedVenue
import uk.makemydaylondon.mmd.data.model.SavedEvent
import uk.makemydaylondon.mmd.data.repository.DayPlanState
import uk.makemydaylondon.mmd.ui.common.ActionErrorDialog
import uk.makemydaylondon.mmd.ui.common.CenteredProgress
import uk.makemydaylondon.mmd.ui.common.DetailSelection
import uk.makemydaylondon.mmd.ui.common.EmptyState
import uk.makemydaylondon.mmd.ui.common.EventRow
import uk.makemydaylondon.mmd.ui.common.MmdScaffold
import uk.makemydaylondon.mmd.ui.common.ReadableWidth
import uk.makemydaylondon.mmd.ui.common.SectionHeader
import uk.makemydaylondon.mmd.ui.common.VenueBadge
import uk.makemydaylondon.mmd.ui.common.rememberFormatter
import uk.makemydaylondon.mmd.ui.common.selectableRow
import uk.makemydaylondon.mmd.ui.common.selectableRowColors
import uk.makemydaylondon.mmd.ui.common.relativeDay
import uk.makemydaylondon.mmd.ui.common.userMessage
import androidx.compose.material.icons.outlined.Share
import androidx.compose.foundation.layout.Row
import androidx.compose.ui.platform.LocalContext
import java.time.LocalDate
import uk.makemydaylondon.mmd.ui.common.ExternalLinks
import androidx.annotation.StringRes
import androidx.compose.material.icons.outlined.FavoriteBorder

private enum class DayPlanTab(@StringRes val title: Int) {
    DayPlan(R.string.tab_day_plan),
    Saved(R.string.saved_title),
    Favourites(R.string.favourites_title),
}

/** The Day Plan (events and venues planned, by day), saved events and favourite venues. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayPlanScreen(
    onOpenEvent: (venueId: Int, eventId: Int) -> Unit,
    onOpenVenue: (Int) -> Unit,
    onLogIn: () -> Unit,
    selection: DetailSelection? = null,
    viewModel: DayPlanViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val refreshing by viewModel.refreshing.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    var tab by rememberSaveable { mutableStateOf(DayPlanTab.DayPlan) }

    val share = rememberDayPlanShare()
    val context = LocalContext.current
    val planDays = DayPlanViewModel.group(state.plannedEvents, state.plannedVenues).map { it.day }

    MmdScaffold(
        stringResource(tab.title),
        onBack = null,
        actions = {
            if (signedIn == true && tab == DayPlanTab.DayPlan && planDays.isNotEmpty()) {
                val title = stringResource(R.string.day_plan_share_title)
                IconButton(onClick = {
                    ExternalLinks.share(context, title, share.text(planDays, state.plannedEvents, state.plannedVenues))
                }) {
                    Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share_day_plan))
                }
            }
        },
    ) { modifier ->
        when (signedIn) {
            null -> CenteredProgress(modifier)
            false -> Box(modifier, contentAlignment = Alignment.TopCenter) {
                EmptyState(
                    Icons.Outlined.BookmarkBorder,
                    stringResource(R.string.saved_signed_out_title),
                    stringResource(R.string.saved_signed_out_message),
                ) { Button(onClick = onLogIn) { Text(stringResource(R.string.action_log_in)) } }
            }
            true -> PullToRefreshBox(isRefreshing = refreshing, onRefresh = viewModel::refresh, modifier = modifier) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                    LazyColumn(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                        item(key = "tabs") {
                            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(16.dp)) {
                                DayPlanTab.entries.forEach { option ->
                                    SegmentedButton(
                                        selected = tab == option,
                                        onClick = { tab = option },
                                        shape = SegmentedButtonDefaults.itemShape(option.ordinal, DayPlanTab.entries.size),
                                    ) {
                                        Text(stringResource(option.title))
                                    }
                                }
                            }
                        }
                        content(
                            state = state,
                            tab = tab,
                            viewModel = viewModel,
                            onOpenEvent = onOpenEvent,
                            onOpenVenue = onOpenVenue,
                            selection = selection,
                        )
                    }
                }
            }
        }
    }
    ActionErrorDialog(actionError, onDismiss = viewModel::dismissError)
}

private fun LazyListScope.content(
    state: DayPlanState,
    tab: DayPlanTab,
    viewModel: DayPlanViewModel,
    onOpenEvent: (Int, Int) -> Unit,
    onOpenVenue: (Int) -> Unit,
    selection: DetailSelection?,
) {
    val loadError = state.error
    val isEmpty = when (tab) {
        DayPlanTab.DayPlan -> state.plannedEvents.isEmpty() && state.plannedVenues.isEmpty()
        DayPlanTab.Saved -> state.events.isEmpty()
        DayPlanTab.Favourites -> state.favourites.isEmpty()
    }

    when {
        loadError != null && state.isEmpty -> item(key = "error") {
            val title = if (tab == DayPlanTab.Favourites) R.string.favourites_load_failed else R.string.saved_load_failed
            EmptyState(Icons.Outlined.CloudOff, stringResource(title), loadError.userMessage()) {
                Button(onClick = viewModel::retry) { Text(stringResource(R.string.action_try_again)) }
            }
        }
        isEmpty -> item(key = "empty") {
            if (state.isLoading) {
                Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                when (tab) {
                    DayPlanTab.DayPlan ->
                        EmptyState(Icons.Outlined.WbSunny, stringResource(R.string.day_plan_empty_title), stringResource(R.string.day_plan_empty_message))
                    DayPlanTab.Saved ->
                        EmptyState(Icons.Outlined.BookmarkBorder, stringResource(R.string.saved_empty_title), stringResource(R.string.saved_empty_message))
                    DayPlanTab.Favourites ->
                        EmptyState(Icons.Outlined.FavoriteBorder, stringResource(R.string.favourites_empty_title), stringResource(R.string.favourites_empty_message))
                }
            }
        }
        // One section per day: events planned then, and venues to visit
        tab == DayPlanTab.DayPlan -> DayPlanViewModel.group(state.plannedEvents, state.plannedVenues).forEach { group ->
            item(key = "day-${group.day}") { DayHeader(group.day, state) }
            items(group.events, key = { "e-${it.id}" }) { planned ->
                PlannedEventRow(planned, viewModel, onOpenEvent, selection)
            }
            items(group.venues, key = { "v-${it.id}" }) { planned ->
                PlannedVenueRow(planned, viewModel, onOpenVenue, selection)
            }
        }
        tab == DayPlanTab.Saved -> items(state.events, key = { "s-${it.eventId}" }) { saved ->
            SavedEventRow(saved, isPlanned = state.isPlanned(saved.eventId), viewModel, onOpenEvent, selection)
        }
        else -> items(state.favourites, key = { "f-${it.venueId}" }) { favourite ->
            val venue = favourite.venue ?: return@items
            VenueSummaryRow(
                venue,
                menu = listOf(stringResource(R.string.action_remove_from_favourites) to { viewModel.unfavourite(favourite) }),
                onOpenVenue = onOpenVenue,
                selection = selection,
            )
        }
    }
}

/** The day, with a button to share just that day's plan */
@Composable
private fun DayHeader(day: LocalDate, state: DayPlanState) {
    val formatter = rememberFormatter()
    val share = rememberDayPlanShare()
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.Bottom) {
        SectionHeader(formatter.relativeDay(day), Modifier.weight(1f))
        IconButton(onClick = {
            ExternalLinks.share(context, formatter.longDay(day), share.text(day, state.plannedEvents, state.plannedVenues))
        }) {
            Icon(Icons.Outlined.Share, contentDescription = stringResource(R.string.action_share_day, formatter.longDay(day)))
        }
    }
}

@Composable
private fun rememberDayPlanShare(): DayPlanShare {
    val formatter = rememberFormatter()
    val title = stringResource(R.string.day_plan_share_title)
    val titleForDay = stringResource(R.string.day_plan_share_title_for_day)
    val footer = stringResource(R.string.day_plan_share_footer)
    return remember(formatter, title, titleForDay, footer) {
        DayPlanShare(formatter, DayPlanShare.Words(title, { day -> titleForDay.format(day) }, footer))
    }
}

@Composable
private fun SavedEventRow(
    saved: SavedEvent,
    isPlanned: Boolean,
    viewModel: DayPlanViewModel,
    onOpenEvent: (Int, Int) -> Unit,
    selection: DetailSelection?,
) {
    val event = saved.event ?: return
    val venueId = saved.venue?.id
    EventRow(
        event = event,
        venueName = saved.venue?.name,
        onClick = { if (venueId != null) onOpenEvent(venueId, event.id) },
        selected = selection?.eventId == event.id,
        trailing = {
            Column(horizontalAlignment = Alignment.End) {
                if (isPlanned) {
                    Badge(containerColor = MaterialTheme.colorScheme.secondaryContainer) { Text(stringResource(R.string.tab_day_plan)) }
                }
                RowMenu(event.title, listOf(stringResource(R.string.action_unsave) to { viewModel.unsave(saved) }))
            }
        },
    )
}

@Composable
private fun PlannedEventRow(
    planned: PlannedEvent,
    viewModel: DayPlanViewModel,
    onOpenEvent: (Int, Int) -> Unit,
    selection: DetailSelection?,
) {
    val venueId = planned.venue?.id
    EventRow(
        event = planned.event,
        venueName = planned.venue?.name,
        onClick = { if (venueId != null) onOpenEvent(venueId, planned.event.id) },
        selected = selection?.eventId == planned.event.id,
        trailing = {
            RowMenu(
                planned.event.title,
                listOf(stringResource(R.string.action_remove_from_day_plan) to { viewModel.removePlan(planned) }),
            )
        },
    )
}

@Composable
private fun PlannedVenueRow(planned: PlannedVenue, viewModel: DayPlanViewModel, onOpenVenue: (Int) -> Unit, selection: DetailSelection?) {
    val venue = planned.venue ?: return
    VenueSummaryRow(
        venue,
        menu = listOf(stringResource(R.string.action_remove_from_day_plan) to { viewModel.removePlan(planned) }),
        onOpenVenue = onOpenVenue,
        selection = selection,
    )
}

/** A venue in the Day Plan or Favourites, with its actions behind a "more" button */
@Composable
private fun VenueSummaryRow(
    venue: PlannedVenue.VenueSummary,
    menu: List<Pair<String, () -> Unit>>,
    onOpenVenue: (Int) -> Unit,
    selection: DetailSelection?,
) {
    val selected = selection?.eventId == null && selection?.venueId == venue.id
    ListItem(
        modifier = Modifier.selectableRow(selected) { onOpenVenue(venue.id) },
        colors = selectableRowColors(selected),
        leadingContent = { VenueBadge(venue.type, hasEvents = true, size = 36.dp) },
        headlineContent = { Text(venue.name) },
        supportingContent = { venue.type?.let { Text(it.name.replaceFirstChar(Char::titlecase)) } },
        trailingContent = { RowMenu(venue.name, menu) },
    )
}

/** A row's actions, behind a "more" button (swipe gestures aren't discoverable or accessible) */
@Composable
private fun RowMenu(itemName: String, actions: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.action_more_for, itemName))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            actions.forEach { (label, action) ->
                DropdownMenuItem(text = { Text(label) }, onClick = {
                    open = false
                    action()
                })
            }
        }
    }
}
