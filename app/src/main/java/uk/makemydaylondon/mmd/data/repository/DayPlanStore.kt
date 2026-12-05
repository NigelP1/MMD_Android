package uk.makemydaylondon.mmd.data.repository

import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import uk.makemydaylondon.mmd.data.model.FavouriteVenue
import uk.makemydaylondon.mmd.data.model.PlannedEvent
import uk.makemydaylondon.mmd.data.model.PlannedVenue
import uk.makemydaylondon.mmd.data.model.SavedEvent
import uk.makemydaylondon.mmd.data.network.ApiException
import uk.makemydaylondon.mmd.data.session.SessionManager
import uk.makemydaylondon.mmd.data.session.SessionState
import uk.makemydaylondon.mmd.di.ApplicationScope

/** Everything the Day Plan, the saved and favourites lists and the detail screens show about the user's plans. */
data class DayPlanState(
    /** Saved events that haven't finished, soonest first */
    val events: List<SavedEvent> = emptyList(),
    /** Events in the Day Plan from today onwards, by day then start time */
    val plannedEvents: List<PlannedEvent> = emptyList(),
    /** Venues in the Day Plan from today onwards, soonest day first */
    val plannedVenues: List<PlannedVenue> = emptyList(),
    /** Favourite venues, most recently added first */
    val favourites: List<FavouriteVenue> = emptyList(),
    val isLoading: Boolean = false,
    /** Set if the last load failed */
    val error: ApiException? = null,
    /** Events being saved, planned or changed right now */
    val changingEvents: Set<Int> = emptySet(),
    /** Venues being added to or taken out of the Day Plan right now */
    val changingVenues: Set<Int> = emptySet(),
    /** Venues being favourited or unfavourited right now */
    val changingFavourites: Set<Int> = emptySet(),
) {
    fun isFavourite(venueId: Int): Boolean = favourites.any { it.venueId == venueId }

    fun savedEvent(eventId: Int): SavedEvent? = events.firstOrNull { it.eventId == eventId }
    fun isSaved(eventId: Int): Boolean = savedEvent(eventId) != null

    /** The days an event is planned for */
    fun plansForEvent(eventId: Int): List<PlannedEvent> = plannedEvents.filter { it.event.id == eventId }
    fun isPlanned(eventId: Int): Boolean = plannedEvents.any { it.event.id == eventId }

    /** The days a venue is planned for */
    fun plansForVenue(venueId: Int): List<PlannedVenue> = plannedVenues.filter { it.venue?.id == venueId }

    val isEmpty: Boolean get() = events.isEmpty() && plannedEvents.isEmpty() && plannedVenues.isEmpty() && favourites.isEmpty()
}

/**
 * The signed-in user's saved events, Day Plan (events and venues, each
 * planned on a day) and favourite venues, shared by every screen so they always agree. Loads
 * when someone signs in and clears on sign out. Changes throw
 * [ApiException]; the state is only updated once the server has accepted them.
 */
@Singleton
class DayPlanStore @Inject constructor(
    private val me: MeRepository,
    private val venues: VenueRepository,
    session: SessionManager,
    @ApplicationScope private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(DayPlanState())
    val state: StateFlow<DayPlanState> = _state.asStateFlow()

    private val loadMutex = Mutex()

    init {
        scope.launch {
            session.state
                .map { (it as? SessionState.SignedIn)?.account?.id }
                .distinctUntilChanged()
                .collect { accountId -> if (accountId != null) load() else _state.value = DayPlanState() }
        }
    }

    suspend fun load() = loadMutex.withLock {
        _state.update { it.copy(isLoading = true) }
        try {
            val loaded = coroutineScope {
                val events = async { me.savedEvents() }
                val plans = async { me.plannedEvents() }
                val venues = async { me.plannedVenues() }
                val favourites = async { me.favouriteVenues() }
                Loaded(events.await(), plans.await(), venues.await(), favourites.await())
            }
            val (loadedEvents, loadedPlans, loadedVenues, loadedFavourites) = loaded
            loadedEvents.forEach { saved -> saved.event?.let(venues::remember) }
            loadedPlans.forEach { venues.remember(it.event) }
            _state.update {
                it.copy(
                    events = loadedEvents.sortedWith(SOONEST_FIRST),
                    plannedEvents = loadedPlans.sortedWith(PLANNED_EVENT_ORDER),
                    plannedVenues = loadedVenues.sortedWith(PLANNED_ORDER),
                    favourites = loadedFavourites.sortedWith(NEWEST_FIRST),
                    error = null,
                )
            }
        } catch (e: ApiException) {
            _state.update { it.copy(error = e) }
        } finally {
            _state.update { it.copy(isLoading = false) }
        }
    }

    /** Saves an event, or removes it (which also takes it out of the Day Plan). */
    suspend fun setSaved(saved: Boolean, eventId: Int) = changingEvent(eventId) {
        if (saved) {
            upsert(me.saveEvent(eventId))
        } else {
            me.unsaveEvent(eventId)
            _state.update { s ->
                s.copy(
                    events = s.events.filterNot { it.eventId == eventId },
                    plannedEvents = s.plannedEvents.filterNot { it.event.id == eventId },
                )
            }
        }
    }

    /** Adds an event to the Day Plan on [day], a day it's on. The server saves it too. */
    suspend fun planEvent(eventId: Int, day: LocalDate) = changingEvent(eventId) {
        val planned = me.planEvent(eventId, day)
        venues.remember(planned.event)
        _state.update { s ->
            s.copy(plannedEvents = (s.plannedEvents.filterNot { it.id == planned.id } + planned).sortedWith(PLANNED_EVENT_ORDER))
        }
        // Already saved on the server; this fetches it for the Saved list
        if (!_state.value.isSaved(eventId)) upsert(me.saveEvent(eventId))
    }

    /** Takes an event out of the Day Plan on one day. It stays saved. */
    suspend fun removePlan(planned: PlannedEvent) = changingEvent(planned.event.id) {
        me.removePlannedEvent(planned.id)
        _state.update { s -> s.copy(plannedEvents = s.plannedEvents.filterNot { it.id == planned.id }) }
    }

    /** Adds a venue to the Day Plan on [day]. */
    suspend fun planVisit(venueId: Int, day: LocalDate) = changingVenue(venueId) {
        val planned = me.planVisit(venueId, day)
        _state.update { s ->
            s.copy(plannedVenues = (s.plannedVenues.filterNot { it.id == planned.id } + planned).sortedWith(PLANNED_ORDER))
        }
    }

    /** Takes a venue out of the Day Plan on one day. */
    suspend fun removePlan(planned: PlannedVenue) = changingVenue(planned.venue?.id ?: -1) {
        me.removePlannedVenue(planned.id)
        _state.update { s -> s.copy(plannedVenues = s.plannedVenues.filterNot { it.id == planned.id }) }
    }

    /** Favourites a venue, or removes it from favourites. */
    suspend fun setFavourite(favourite: Boolean, venueId: Int) {
        _state.update { it.copy(changingFavourites = it.changingFavourites + venueId) }
        try {
            if (favourite) {
                val added = me.addFavourite(venueId)
                _state.update { s ->
                    s.copy(favourites = (s.favourites.filterNot { it.venueId == venueId } + added).sortedWith(NEWEST_FIRST))
                }
            } else {
                me.removeFavourite(venueId)
                _state.update { s -> s.copy(favourites = s.favourites.filterNot { it.venueId == venueId }) }
            }
        } finally {
            _state.update { it.copy(changingFavourites = it.changingFavourites - venueId) }
        }
    }

    private data class Loaded(
        val events: List<SavedEvent>,
        val plans: List<PlannedEvent>,
        val venues: List<PlannedVenue>,
        val favourites: List<FavouriteVenue>,
    )

    private fun upsert(saved: SavedEvent) {
        saved.event?.let(venues::remember)
        _state.update { s ->
            s.copy(events = (s.events.filterNot { it.eventId == saved.eventId } + saved).sortedWith(SOONEST_FIRST))
        }
    }

    private suspend fun changingEvent(eventId: Int, block: suspend () -> Unit) {
        _state.update { it.copy(changingEvents = it.changingEvents + eventId) }
        try {
            block()
        } finally {
            _state.update { it.copy(changingEvents = it.changingEvents - eventId) }
        }
    }

    private suspend fun changingVenue(venueId: Int, block: suspend () -> Unit) {
        _state.update { it.copy(changingVenues = it.changingVenues + venueId) }
        try {
            block()
        } finally {
            _state.update { it.copy(changingVenues = it.changingVenues - venueId) }
        }
    }

    companion object {
        /** By start day, then start time (untimed events last), as the server orders them */
        val SOONEST_FIRST: Comparator<SavedEvent> = compareBy(
            { it.event?.startsOn ?: LocalDate.MAX },
            { it.event?.startTime ?: "99" },
        )

        /** By day, then start time (untimed events last), as the server orders them */
        val PLANNED_EVENT_ORDER: Comparator<PlannedEvent> = compareBy({ it.day }, { it.event.startTime ?: "99" }, { it.id })

        val PLANNED_ORDER: Comparator<PlannedVenue> = compareBy({ it.day }, { it.id })

        /** ISO 8601 times from the server, all in the same zone, sort as text */
        val NEWEST_FIRST: Comparator<FavouriteVenue> = compareByDescending<FavouriteVenue> { it.addedAt }.thenByDescending { it.venueId }
    }
}
