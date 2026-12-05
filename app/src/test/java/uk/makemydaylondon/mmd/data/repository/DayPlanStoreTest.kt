package uk.makemydaylondon.mmd.data.repository

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Before
import org.junit.Test
import uk.makemydaylondon.mmd.data.model.Account
import uk.makemydaylondon.mmd.data.model.LoginResponse
import uk.makemydaylondon.mmd.data.network.AuthInterceptor
import uk.makemydaylondon.mmd.data.session.FakeTokenStore
import uk.makemydaylondon.mmd.data.session.SessionManager
import uk.makemydaylondon.mmd.di.NetworkModule

/** DayPlanStore against the real API client and a MockWebServer. */
class DayPlanStoreTest {

    private val server = MockWebServer()
    private val requests = mutableListOf<String>()
    private lateinit var session: SessionManager
    private lateinit var store: DayPlanStore
    private lateinit var venues: VenueRepository

    private fun eventJson(id: Int, starts: String, ends: String = starts, time: String? = null) =
        """{"id":$id,"venue_id":7,"title":"Event $id","starts_on":"$starts","ends_on":"$ends"${time?.let { ""","start_time":"$it"""" } ?: ""}}"""

    private fun savedJson(id: Int, starts: String) = """
        {"event_id":$id,"in_my_day":false,"saved_at":"2026-11-01T10:00:00+00:00","event":${eventJson(id, starts)},
         "venue":{"id":7,"name":"Tate","location":{"latitude":51.5,"longitude":-0.1}}}
    """.trimIndent()

    private fun plannedJson(id: Int, eventId: Int, day: String, time: String? = null) =
        """{"id":$id,"day":"$day","event":${eventJson(eventId, "2026-11-20", "2026-12-20", time)},"venue":{"id":7,"name":"Tate"}}"""

    private fun favouriteJson(venueId: Int, addedAt: String) =
        """{"venue_id":$venueId,"added_at":"$addedAt","venue":{"id":$venueId,"name":"Venue $venueId","address":[],"location":{}}}"""

    @Before
    fun setUp() {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val line = "${request.method} ${request.url.encodedPath}"
                synchronized(requests) { requests += line + (request.body?.utf8()?.let { " $it" } ?: "") }
                val body = when (line) {
                    "GET /api/v1/me/saved-events" -> """{"data":[${savedJson(2, "2026-12-01")},${savedJson(1, "2026-11-20")}]}"""
                    "GET /api/v1/me/planned-events" ->
                        """{"data":[${plannedJson(21, 2, "2026-12-02")},${plannedJson(20, 1, "2026-11-21", "19:00")},${plannedJson(22, 1, "2026-12-02", "10:00")}]}"""
                    "GET /api/v1/me/planned-venues" -> """{"data":[{"id":5,"day":"2026-11-20","venue":{"id":7,"name":"Tate"}}]}"""
                    "GET /api/v1/me/favourite-venues" -> """{"data":[${favouriteJson(8, "2026-11-02T09:00:00+00:00")},${favouriteJson(7, "2026-11-01T09:00:00+00:00")}]}"""
                    "PUT /api/v1/me/favourite-venues/9" -> """{"data":${favouriteJson(9, "2026-11-30T12:00:00+00:00")}}"""
                    "DELETE /api/v1/me/favourite-venues/8" -> return MockResponse.Builder().code(204).build()
                    "POST /api/v1/me/planned-events" -> """{"data":${plannedJson(30, 3, "2026-11-25")}}"""
                    "POST /api/v1/me/saved-events" -> """{"data":${savedJson(3, "2026-11-25")}}"""
                    "DELETE /api/v1/me/saved-events/2", "DELETE /api/v1/me/planned-events/20" -> return MockResponse.Builder().code(204).build()
                    else -> return MockResponse.Builder().code(404).build()
                }
                return MockResponse.Builder().code(200).body(body).addHeader("Content-Type", "application/json").build()
            }
        }
        server.start()
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        session = SessionManager(FakeTokenStore(), scope)
        val client = OkHttpClient.Builder().addInterceptor(AuthInterceptor(session)).build()
        val api = NetworkModule.createApi(server.url("/api/v1/").toString(), client)
        venues = VenueRepository(api)
        store = DayPlanStore(MeRepository(api), venues, session, scope)
    }

    @After
    fun tearDown() {
        server.close()
    }

    private suspend fun signIn() {
        session.signIn(LoginResponse("1|token", "2027-01-01", Account(id = 1, firstName = "Ada")))
        withTimeout(5_000) { store.state.first { it.events.isNotEmpty() && !it.isLoading } }
    }

    @Test
    fun loadsOnSignInSoonestFirstAndClearsOnSignOut() = runBlocking {
        signIn()
        val state = store.state.value
        assertThat(state.events.map { it.eventId }).containsExactly(1, 2).inOrder()
        // By day, then start time with untimed events last
        assertThat(state.plannedEvents.map { it.id }).containsExactly(20, 22, 21).inOrder()
        assertThat(state.plansForEvent(1).map { it.day.toString() }).containsExactly("2026-11-21", "2026-12-02")
        assertThat(state.plansForVenue(7).map { it.id }).containsExactly(5)
        assertThat(state.favourites.map { it.venueId }).containsExactly(8, 7).inOrder()
        // Saved events are remembered for the event screen
        assertThat(venues.cachedEvent(2)?.title).isEqualTo("Event 2")

        session.signOut()
        assertThat(store.state.value).isEqualTo(DayPlanState())
    }

    @Test
    fun planningAnUnsavedEventAddsItToTheDayPlanAndSaved() = runBlocking {
        signIn()
        store.planEvent(eventId = 3, day = LocalDate.of(2026, 11, 25))
        assertThat(requests).contains("""POST /api/v1/me/planned-events {"event_id":3,"day":"2026-11-25"}""")
        assertThat(store.state.value.plansForEvent(3).map { it.id }).containsExactly(30)
        assertThat(store.state.value.events.map { it.eventId }).containsExactly(1, 3, 2).inOrder()
        assertThat(store.state.value.changingEvents).isEmpty()
    }

    @Test
    fun removingAPlanKeepsTheEventSaved() = runBlocking {
        signIn()
        store.removePlan(store.state.value.plansForEvent(1).first())
        assertThat(store.state.value.plansForEvent(1).map { it.id }).containsExactly(22)
        assertThat(store.state.value.isSaved(1)).isTrue()
    }

    @Test
    fun favouritesAreNewestFirst() = runBlocking {
        signIn()
        store.setFavourite(true, venueId = 9)
        assertThat(store.state.value.favourites.map { it.venueId }).containsExactly(9, 8, 7).inOrder()
        store.setFavourite(false, venueId = 8)
        assertThat(store.state.value.isFavourite(8)).isFalse()
        assertThat(store.state.value.changingFavourites).isEmpty()
    }

    @Test
    fun unsavingRemovesTheEventAndItsPlans() = runBlocking {
        signIn()
        store.setSaved(false, eventId = 2)
        assertThat(store.state.value.isSaved(2)).isFalse()
        assertThat(store.state.value.isPlanned(2)).isFalse()
    }
}
