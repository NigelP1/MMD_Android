package uk.makemydaylondon.mmd.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uk.makemydaylondon.mmd.data.model.Interest
import uk.makemydaylondon.mmd.data.model.Profile
import uk.makemydaylondon.mmd.data.network.ApiException
import uk.makemydaylondon.mmd.data.repository.DayPlanStore
import uk.makemydaylondon.mmd.data.repository.MeRepository
import uk.makemydaylondon.mmd.di.ApplicationScope
import uk.makemydaylondon.mmd.ui.common.LoadState

/**
 * Interests and email preferences, for the Interests and Emails sheets (and
 * the Interests page after creating an account). Changes save shortly after
 * the last one, so tapping several interests in a row sends one request.
 */
@HiltViewModel
class PreferencesViewModel @Inject constructor(
    private val me: MeRepository,
    dayPlan: DayPlanStore,
    @ApplicationScope private val appScope: CoroutineScope,
) : ViewModel() {

    /** What's on screen */
    private val _state = MutableStateFlow<LoadState<Profile>>(LoadState.Loading)
    val state: StateFlow<LoadState<Profile>> = _state.asStateFlow()

    /** The new-events email only covers favourite venues, so without any it'd be empty */
    val hasFavourites: StateFlow<Boolean> = dayPlan.state
        .map { it.favourites.isNotEmpty() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), true)

    private val _saveError = MutableStateFlow<ApiException?>(null)
    val saveError: StateFlow<ApiException?> = _saveError.asStateFlow()

    /** What the server has */
    private var stored: Profile? = null
    /** The pause before saving */
    private var saveJob: Job? = null
    /** A save started by [close], which outlives the screen */
    private var closingSave: Job? = null
    /** Closed since loading, so the next [open] fetches the profile again */
    private var stale = false

    init {
        load()
    }

    fun load() {
        viewModelScope.launch {
            _state.value = LoadState.Loading
            // Wait for changes made just before closing, so they aren't overwritten
            closingSave?.join()
            _state.value = try {
                me.profile().also { stored = it }.let { LoadState.Loaded(it) }
            } catch (e: ApiException) {
                LoadState.Failed(e)
            }
        }
    }

    /** A sheet is opening: reload if it has been closed before, as it may have changed elsewhere */
    fun open() {
        if (stale) {
            stale = false
            load()
        }
    }

    /** A sheet is closing: save any change now rather than after the pause */
    fun close() {
        stale = true
        if (saveJob?.isActive == true) {
            saveJob?.cancel()
            closingSave = appScope.launch { save() }
        }
    }

    fun setInterest(interest: Interest, on: Boolean) = edit {
        val interests = if (on) it.interests + interest else it.interests - interest
        // The map filter needs at least one interest
        it.copy(interests = interests, onlyMyInterests = it.onlyMyInterests && interests.isNotEmpty())
    }

    fun setOnlyMyInterests(on: Boolean) = edit { it.copy(onlyMyInterests = on && it.interests.isNotEmpty()) }

    fun setEmailNewEvents(on: Boolean) = edit { it.copy(emailNewEvents = on) }

    fun setEmailEndingReminders(on: Boolean) = edit { it.copy(emailEndingReminders = on) }

    fun setEmailDayPlanReminders(on: Boolean) = edit { it.copy(emailDayPlanReminders = on) }

    private fun edit(change: (Profile) -> Profile) {
        val current = (_state.value as? LoadState.Loaded)?.value ?: return
        _state.value = LoadState.Loaded(change(current))
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(SAVE_PAUSE_MS)
            save()
        }
    }

    private suspend fun save() {
        val profile = (_state.value as? LoadState.Loaded)?.value ?: return
        if (profile == stored) return
        try {
            stored = me.updateProfile(profile)
            _saveError.value = null
        } catch (e: ApiException) {
            _saveError.value = e
        }
    }

    /** Leaving during the pause cancels the save above, so finish it outside the screen */
    override fun onCleared() {
        val profile = (_state.value as? LoadState.Loaded)?.value
        if (profile != null && profile != stored && closingSave?.isActive != true) {
            appScope.launch { runCatching { me.updateProfile(profile) } }
        }
    }

    private companion object {
        const val SAVE_PAUSE_MS = 600L
    }
}
