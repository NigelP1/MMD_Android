package uk.makemydaylondon.mmd.ui.dayplan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import java.time.LocalDate
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import uk.makemydaylondon.mmd.data.model.FavouriteVenue
import uk.makemydaylondon.mmd.data.model.London
import uk.makemydaylondon.mmd.data.model.PlannedEvent
import uk.makemydaylondon.mmd.data.model.PlannedVenue
import uk.makemydaylondon.mmd.data.model.SavedEvent
import uk.makemydaylondon.mmd.data.network.ApiException
import uk.makemydaylondon.mmd.data.repository.DayPlanState
import uk.makemydaylondon.mmd.data.repository.DayPlanStore
import uk.makemydaylondon.mmd.data.session.SessionManager
import uk.makemydaylondon.mmd.data.session.SessionState

/** One day in the Day Plan: the events planned then and the venues to visit */
data class DayPlanGroup(val day: LocalDate, val events: List<PlannedEvent>, val venues: List<PlannedVenue>)

@HiltViewModel
class DayPlanViewModel @Inject constructor(
    private val store: DayPlanStore,
    session: SessionManager,
) : ViewModel() {

    val state: StateFlow<DayPlanState> = store.state

    val signedIn: StateFlow<Boolean?> = session.state
        .map { if (it == SessionState.Loading) null else it is SessionState.SignedIn }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _refreshing = MutableStateFlow(false)
    val refreshing: StateFlow<Boolean> = _refreshing.asStateFlow()

    private val _actionError = MutableStateFlow<ApiException?>(null)
    val actionError: StateFlow<ApiException?> = _actionError.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            _refreshing.value = true
            store.load()
            _refreshing.value = false
        }
    }

    fun retry() {
        viewModelScope.launch { store.load() }
    }

    fun unsave(saved: SavedEvent) = change { store.setSaved(false, saved.eventId) }

    fun removePlan(planned: PlannedEvent) = change { store.removePlan(planned) }

    fun removePlan(planned: PlannedVenue) = change { store.removePlan(planned) }

    fun unfavourite(favourite: FavouriteVenue) = change { store.setFavourite(false, favourite.venueId) }

    fun dismissError() {
        _actionError.value = null
    }

    private fun change(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: ApiException) {
                _actionError.value = e
            }
        }
    }

    companion object {
        /** The Day Plan grouped by planned day, from today onwards */
        fun group(events: List<PlannedEvent>, venues: List<PlannedVenue>, today: LocalDate = London.today()): List<DayPlanGroup> {
            val eventsByDay = events.filter { it.day >= today }.groupBy { it.day }
            val venuesByDay = venues.filter { it.day >= today && it.venue != null }.groupBy { it.day }
            return (eventsByDay.keys + venuesByDay.keys).sorted().map { day ->
                DayPlanGroup(day, eventsByDay[day].orEmpty(), venuesByDay[day].orEmpty())
            }
        }
    }
}
