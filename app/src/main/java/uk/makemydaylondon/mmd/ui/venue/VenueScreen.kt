package uk.makemydaylondon.mmd.ui.venue

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import uk.makemydaylondon.mmd.ui.explore.VenueLocationMap
import androidx.compose.foundation.clickable
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Accessible
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.filled.LocalCafe
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Train
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.outlined.ConfirmationNumber
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import uk.makemydaylondon.mmd.R
import uk.makemydaylondon.mmd.data.model.Facilities
import uk.makemydaylondon.mmd.data.model.Venue
import uk.makemydaylondon.mmd.data.repository.DayPlanState
import uk.makemydaylondon.mmd.ui.common.ActionErrorDialog
import uk.makemydaylondon.mmd.ui.common.CenteredProgress
import uk.makemydaylondon.mmd.ui.common.DayPickerDialog
import uk.makemydaylondon.mmd.ui.common.DetailRow
import uk.makemydaylondon.mmd.ui.common.ErrorMessage
import uk.makemydaylondon.mmd.ui.common.EventRow
import uk.makemydaylondon.mmd.ui.common.ExternalLinks
import uk.makemydaylondon.mmd.ui.common.Footnote
import uk.makemydaylondon.mmd.ui.common.LoadState
import uk.makemydaylondon.mmd.ui.common.MmdScaffold
import uk.makemydaylondon.mmd.ui.common.PlannedDayRow
import uk.makemydaylondon.mmd.ui.common.ReadableWidth
import uk.makemydaylondon.mmd.ui.common.SectionHeader
import uk.makemydaylondon.mmd.ui.common.VenueBadge
import uk.makemydaylondon.mmd.ui.common.VenueStyle
import uk.makemydaylondon.mmd.ui.common.WalkingDirectionsRow
import uk.makemydaylondon.mmd.ui.common.rememberFormatter
import uk.makemydaylondon.mmd.ui.common.relativeDay

/** A venue: opening status, facilities, favourite, the Day Plan, website, how to get there, Instagram, description and upcoming events. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VenueScreen(
    onBack: () -> Unit,
    onOpenEvent: (venueId: Int, eventId: Int) -> Unit,
    onLogIn: () -> Unit,
    onShowMap: () -> Unit,
    viewModel: VenueViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val dayPlan by viewModel.dayPlan.collectAsStateWithLifecycle()
    val signedIn by viewModel.signedIn.collectAsStateWithLifecycle()
    val actionError by viewModel.actionError.collectAsStateWithLifecycle()
    var pickingDay by rememberSaveable { mutableStateOf(false) }

    val venue = (state as? LoadState.Loaded)?.value
    val hasMap = venue?.location?.isKnown == true
    val sheetState = rememberStandardBottomSheetState(initialValue = SheetValue.PartiallyExpanded, skipHiddenState = true)
    val scope = rememberCoroutineScope()
    val mapShowing = sheetState.targetValue == SheetValue.PartiallyExpanded

    MmdScaffold(
        title = venue?.name.orEmpty(),
        onBack = onBack,
        actions = {
            // The sheet can be dragged, but not everyone can drag
            if (hasMap) {
                IconButton(onClick = { scope.launch { if (mapShowing) sheetState.expand() else sheetState.partialExpand() } }) {
                    Icon(
                        if (mapShowing) Icons.AutoMirrored.Filled.ViewList else Icons.Filled.Map,
                        contentDescription = stringResource(if (mapShowing) R.string.action_show_details else R.string.action_show_map),
                    )
                }
            }
        },
    ) { modifier ->
        when (val s = state) {
            LoadState.Loading -> CenteredProgress(modifier)
            is LoadState.Failed -> ErrorMessage(s.error, onRetry = viewModel::load, modifier = modifier)
            is LoadState.Loaded -> {
                val details: @Composable (Modifier) -> Unit = { listModifier ->
                    Box(listModifier, contentAlignment = Alignment.TopCenter) {
                        LazyColumn(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                            venueDetails(
                                venue = s.value,
                                dayPlan = dayPlan,
                                signedIn = signedIn,
                                onAddToDayPlan = { if (signedIn) pickingDay = true else onLogIn() },
                                onRemovePlan = viewModel::removePlan,
                                onSetFavourite = { if (signedIn) viewModel.setFavourite(it) else onLogIn() },
                                onOpenEvent = { onOpenEvent(s.value.id, it) },
                                onShowMap = onShowMap,
                            )
                        }
                    }
                }
                if (hasMap) {
                    VenueWithMap(s.value, sheetState, details, modifier)
                } else {
                    details(modifier)
                }
            }
        }
    }

    if (pickingDay) {
        DayPickerDialog(
            initialDay = viewModel.date,
            confirmLabel = stringResource(R.string.action_add),
            onPick = viewModel::planVisit,
            onDismiss = { pickingDay = false },
        )
    }
    ActionErrorDialog(actionError, onDismiss = viewModel::dismissError)
}

/**
 * The venue's details in a sheet over a map centred on it. The sheet starts
 * low, with the venue's name showing and the map above; pull it up for the rest.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VenueWithMap(
    venue: Venue,
    sheetState: SheetState,
    details: @Composable (Modifier) -> Unit,
    modifier: Modifier,
) {
    BoxWithConstraints(modifier) {
        val peekHeight = (maxHeight * 0.3f).coerceAtLeast(MinPeekHeight)
        BottomSheetScaffold(
            scaffoldState = rememberBottomSheetScaffoldState(sheetState),
            sheetPeekHeight = peekHeight,
            // The same as the rows inside it, so the header doesn't look like a separate panel
            sheetContainerColor = MaterialTheme.colorScheme.surface,
            sheetContent = { details(Modifier.fillMaxSize()) },
        ) {
            VenueLocationMap(
                venue,
                // Centre the pin in the part of the map the pulled-down sheet leaves
                contentPadding = PaddingValues(bottom = peekHeight),
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/** Enough for the drag handle and the venue's name */
private val MinPeekHeight = 140.dp

private fun LazyListScope.venueDetails(
    venue: Venue,
    dayPlan: DayPlanState,
    signedIn: Boolean,
    onAddToDayPlan: () -> Unit,
    onRemovePlan: (uk.makemydaylondon.mmd.data.model.PlannedVenue) -> Unit,
    onSetFavourite: (Boolean) -> Unit,
    onOpenEvent: (Int) -> Unit,
    onShowMap: () -> Unit,
) {
    item(key = "header") { Header(venue) }

    // The Day Plan: the days this venue is planned for, and a button to add another
    item(key = "dayplan-divider") { HorizontalDivider(Modifier.padding(vertical = 8.dp)) }

    // Favourite
    item(key = "favourite") {
        val isFavourite = dayPlan.isFavourite(venue.id)
        DetailRow(
            if (isFavourite) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
            stringResource(if (isFavourite) R.string.action_remove_from_favourites else R.string.action_add_to_favourites),
            onClick = { onSetFavourite(!isFavourite) },
            enabled = venue.id !in dayPlan.changingFavourites,
        )
    }

    val plans = dayPlan.plansForVenue(venue.id)
    val changing = venue.id in dayPlan.changingVenues
    items(plans, key = { "plan-${it.id}" }) { planned ->
        PlannedDayRow(planned.day, enabled = !changing, onRemove = { onRemovePlan(planned) })
    }
    item(key = "dayplan-add") {
        DetailRow(
            Icons.Outlined.WbSunny,
            stringResource(if (plans.isEmpty()) R.string.action_add_to_day_plan else R.string.action_add_another_day),
            onClick = onAddToDayPlan,
            enabled = !changing,
        )
        if (!signedIn) Footnote(stringResource(R.string.venue_log_in_to_plan))
    }

    venue.website?.let { website ->
        item(key = "website") {
            val context = LocalContext.current
            DetailRow(Icons.Outlined.Language, stringResource(R.string.action_visit_website), onClick = {
                ExternalLinks.openWebPage(context, website)
            })
        }
    }

    item(key = "getting-there") { GettingThere(venue, onShowMap) }

    venue.instagram?.let { instagram ->
        item(key = "instagram") { InstagramRow(instagram, venue.instagramHandle) }
    }

    venue.description?.takeIf { it.isNotBlank() }?.let { description ->
        item(key = "about") {
            SectionHeader(stringResource(R.string.section_about))
            Text(description, Modifier.padding(horizontal = 16.dp, vertical = 4.dp))
        }
    }

    item(key = "events-header") { SectionHeader(stringResource(R.string.section_upcoming_events)) }
    val events = venue.events.orEmpty()
    if (events.isEmpty()) {
        item(key = "no-events") { Footnote(stringResource(R.string.venue_no_events)) }
    } else {
        items(events, key = { "event-${it.id}" }) { event ->
            EventRow(event, onClick = { onOpenEvent(event.id) }, showsDetails = true)
        }
    }
}

@Composable
private fun Header(venue: Venue) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            VenueBadge(venue.type, hasEvents = true, size = 48.dp)
            Column {
                Text(venue.name, style = MaterialTheme.typography.titleLarge)
                venue.type?.let {
                    Text(
                        it.name.replaceFirstChar(Char::titlecase),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        venue.opening?.takeIf { it.message.isNotEmpty() }?.let { opening ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                val color = VenueStyle.statusColor(opening.status)
                Icon(Icons.Filled.Schedule, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
                Text(opening.message, color = color)
            }
        }
        FacilitiesRow(venue.facilities)
    }
}

/** Step-free access, free entry, Wi-Fi and café, when available, each an icon with a caption. */
@Composable
private fun FacilitiesRow(facilities: Facilities) {
    data class Item(val available: Boolean, val icon: ImageVector, val caption: Int, val description: Int)

    val items = listOf(
        Item(facilities.stepFreeAccess, Icons.AutoMirrored.Filled.Accessible, R.string.facility_access, R.string.facility_access_description),
        Item(facilities.freeEntry, Icons.Outlined.ConfirmationNumber, R.string.facility_free, R.string.facility_free_description),
        Item(facilities.wifi, Icons.Filled.Wifi, R.string.facility_wifi, R.string.facility_wifi),
        Item(facilities.cafe, Icons.Filled.LocalCafe, R.string.facility_cafe, R.string.facility_cafe),
    ).filter { it.available }
    if (items.isEmpty()) return

    Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        items.forEach { item ->
            val description = stringResource(item.description)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.clearAndSetSemantics { contentDescription = description },
            ) {
                Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    stringResource(item.caption),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** "View on Instagram", the call to action Instagram's brand rules ask for beside their glyph */
@Composable
private fun InstagramRow(url: String, handle: String?) {
    val context = LocalContext.current
    ListItem(
        modifier = Modifier.clickable(role = Role.Button) { ExternalLinks.openInstagram(context, url) },
        leadingContent = {
            Icon(painterResource(R.drawable.ic_instagram), contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        },
        headlineContent = { Text(stringResource(R.string.action_view_on_instagram), color = MaterialTheme.colorScheme.primary) },
        supportingContent = handle?.let { { Text(it, maxLines = 1, overflow = TextOverflow.Ellipsis) } },
    )
}

@Composable
private fun GettingThere(venue: Venue, onShowMap: () -> Unit) {
    val context = LocalContext.current
    Column {
        SectionHeader(stringResource(R.string.section_getting_there))
        if (venue.address.isNotEmpty()) DetailRow(Icons.Filled.Place, venue.address.joinToString(", "))
        venue.transport?.stations?.takeIf { it.isNotEmpty() }?.let { DetailRow(Icons.Filled.Train, it.joinToString(", ")) }
        venue.transport?.bus?.takeIf { it.isNotBlank() }?.let { DetailRow(Icons.Filled.DirectionsBus, it) }
        if (venue.location.isKnown) {
            WalkingDirectionsRow(venue, onShowMap)
            DetailRow(Icons.Filled.Map, stringResource(R.string.action_open_in_maps), onClick = {
                ExternalLinks.openInMaps(context, venue)
            })
        }
    }
}
