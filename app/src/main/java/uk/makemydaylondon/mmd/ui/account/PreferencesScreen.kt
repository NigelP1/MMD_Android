package uk.makemydaylondon.mmd.ui.account

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import uk.makemydaylondon.mmd.R
import uk.makemydaylondon.mmd.data.model.Interest
import uk.makemydaylondon.mmd.data.model.Profile
import uk.makemydaylondon.mmd.ui.common.CenteredProgress
import uk.makemydaylondon.mmd.ui.common.ErrorMessage
import uk.makemydaylondon.mmd.ui.common.Footnote
import uk.makemydaylondon.mmd.ui.common.GeneralError
import uk.makemydaylondon.mmd.ui.common.LoadState
import uk.makemydaylondon.mmd.ui.common.MmdScaffold
import uk.makemydaylondon.mmd.ui.common.ReadableWidth
import uk.makemydaylondon.mmd.ui.common.SectionHeader
import uk.makemydaylondon.mmd.ui.common.VenueStyle

/** Which preferences to show. Each has its own sheet on the Account tab. */
enum class PreferencesPart(@StringRes val title: Int) {
    Interests(R.string.interests_title),
    Emails(R.string.emails_title),
}

/** Interests as a page, shown after creating an account */
@Composable
fun InterestsScreen(onBack: () -> Unit, viewModel: PreferencesViewModel = hiltViewModel()) {
    MmdScaffold(stringResource(R.string.interests_title), onBack = onBack) { modifier ->
        Preferences(PreferencesPart.Interests, viewModel, modifier)
    }
}

/** The Interests or Emails sheet. Changes save as they're made, and when it closes. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PreferencesSheet(part: PreferencesPart, onDismiss: () -> Unit, viewModel: PreferencesViewModel = hiltViewModel()) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val close = {
        viewModel.close()
        onDismiss()
    }
    LaunchedEffect(part) { viewModel.open() }

    ModalBottomSheet(onDismissRequest = close, sheetState = sheetState) {
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                stringResource(part.title),
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f).semantics { heading() },
            )
            TextButton(onClick = { scope.launch { sheetState.hide() }.invokeOnCompletion { close() } }) {
                Text(stringResource(R.string.action_done))
            }
        }
        Preferences(part, viewModel, Modifier.padding(bottom = 16.dp))
    }
}

@Composable
private fun Preferences(part: PreferencesPart, viewModel: PreferencesViewModel, modifier: Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val saveError by viewModel.saveError.collectAsStateWithLifecycle()
    val hasFavourites by viewModel.hasFavourites.collectAsStateWithLifecycle()

    when (val s = state) {
        // A sheet sizes to its content, so these get a height of their own
        LoadState.Loading -> CenteredProgress(modifier.height(240.dp))
        is LoadState.Failed -> ErrorMessage(s.error, onRetry = viewModel::load, modifier = modifier.height(240.dp))
        is LoadState.Loaded -> Box(modifier, contentAlignment = Alignment.TopCenter) {
            LazyColumn(Modifier.widthIn(max = ReadableWidth).fillMaxWidth()) {
                when (part) {
                    PreferencesPart.Interests -> interests(s.value, viewModel)
                    PreferencesPart.Emails -> emails(s.value, hasFavourites, viewModel)
                }
                item { GeneralError(saveError, shownFields = emptyList(), modifier = Modifier.padding(16.dp)) }
            }
        }
    }
}

private fun LazyListScope.interests(profile: Profile, viewModel: PreferencesViewModel) {
    item { SectionHeader(stringResource(R.string.interests_header)) }
    items(Interest.entries) { interest ->
        SwitchRow(
            title = stringResource(VenueStyle.title(interest)),
            icon = VenueStyle.icon(interest),
            checked = interest in profile.interests,
            onCheckedChange = { viewModel.setInterest(interest, it) },
        )
    }
    item {
        SwitchRow(
            title = stringResource(R.string.interests_only_mine),
            checked = profile.onlyMyInterests,
            enabled = profile.interests.isNotEmpty(),
            onCheckedChange = viewModel::setOnlyMyInterests,
        )
        Footnote(
            stringResource(
                if (profile.interests.isEmpty()) R.string.interests_only_mine_none else R.string.interests_only_mine_help,
            ),
        )
    }
}

private fun LazyListScope.emails(profile: Profile, hasFavourites: Boolean, viewModel: PreferencesViewModel) {
    item {
        SwitchRow(
            title = stringResource(R.string.emails_new_events),
            subtitle = stringResource(R.string.emails_new_events_help),
            checked = profile.emailNewEvents,
            onCheckedChange = viewModel::setEmailNewEvents,
        )
        SwitchRow(
            title = stringResource(R.string.emails_ending_soon),
            subtitle = stringResource(R.string.emails_ending_soon_help),
            checked = profile.emailEndingReminders,
            onCheckedChange = viewModel::setEmailEndingReminders,
        )
        SwitchRow(
            title = stringResource(R.string.emails_day_plan_reminders),
            subtitle = stringResource(R.string.emails_day_plan_reminders_help),
            checked = profile.emailDayPlanReminders,
            onCheckedChange = viewModel::setEmailDayPlanReminders,
        )
        // The new-events email only covers favourites, so it'd be empty
        if (profile.emailNewEvents && !hasFavourites) {
            Footnote(stringResource(R.string.emails_new_events_no_favourites))
        }
    }
}

/** A whole-row switch, so the label is part of the touch target and read with it */
@Composable
private fun SwitchRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    icon: ImageVector? = null,
    subtitle: String? = null,
    enabled: Boolean = true,
) {
    ListItem(
        modifier = Modifier.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange),
        leadingContent = icon?.let { { Icon(it, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant) } },
        headlineContent = { Text(title) },
        supportingContent = subtitle?.let { { Text(it) } },
        trailingContent = { Switch(checked = checked, onCheckedChange = null, enabled = enabled) },
        // The page's or sheet's own background
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
    )
}
