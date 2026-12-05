package uk.makemydaylondon.mmd.data.repository

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import android.os.Build
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import uk.makemydaylondon.mmd.BuildConfig
import uk.makemydaylondon.mmd.data.model.ContactRequest
import uk.makemydaylondon.mmd.data.model.ContactTopic
import uk.makemydaylondon.mmd.data.model.FavouriteVenue
import uk.makemydaylondon.mmd.data.model.Passkey
import uk.makemydaylondon.mmd.data.model.PasskeyChallenge
import uk.makemydaylondon.mmd.data.model.PasskeyRegisterRequest
import uk.makemydaylondon.mmd.data.model.PlanEventRequest
import uk.makemydaylondon.mmd.data.model.PlanVisitRequest
import uk.makemydaylondon.mmd.data.model.PlannedEvent
import uk.makemydaylondon.mmd.data.model.PlannedVenue
import uk.makemydaylondon.mmd.data.model.Profile
import uk.makemydaylondon.mmd.data.model.SaveEventRequest
import uk.makemydaylondon.mmd.data.model.SavedEvent
import uk.makemydaylondon.mmd.data.network.MmdApi
import uk.makemydaylondon.mmd.data.network.apiCall

/** The signed-in user's profile, saved events, Day Plan, favourites and passkeys. */
@Singleton
class MeRepository @Inject constructor(private val api: MmdApi) {

    /** Bumped after each profile change, so nearby searches (filtered by interests) can reload */
    private val _profileRevision = MutableStateFlow(0)
    val profileRevision: StateFlow<Int> = _profileRevision.asStateFlow()

    suspend fun profile(): Profile = apiCall { api.profile() }.data

    suspend fun updateProfile(profile: Profile): Profile =
        apiCall { api.updateProfile(profile) }.data.also { _profileRevision.update { it + 1 } }

    /** Saved events that haven't finished, soonest first */
    suspend fun savedEvents(includePast: Boolean = false): List<SavedEvent> =
        apiCall { api.savedEvents(includePast = if (includePast) 1 else null) }.data

    /** Saves an event, or returns it if it's already saved */
    suspend fun saveEvent(eventId: Int): SavedEvent = apiCall { api.saveEvent(SaveEventRequest(eventId)) }.data

    /** Removes a saved event, and takes it out of the Day Plan */
    suspend fun unsaveEvent(eventId: Int) = apiCall { api.unsaveEvent(eventId) }

    suspend fun plannedEvents(): List<PlannedEvent> = apiCall { api.plannedEvents() }.data

    suspend fun planEvent(eventId: Int, day: LocalDate): PlannedEvent =
        apiCall { api.planEvent(PlanEventRequest(eventId, day)) }.data

    suspend fun removePlannedEvent(id: Int) = apiCall { api.removePlannedEvent(id) }

    suspend fun plannedVenues(): List<PlannedVenue> = apiCall { api.plannedVenues() }.data

    suspend fun planVisit(venueId: Int, day: LocalDate): PlannedVenue =
        apiCall { api.planVisit(PlanVisitRequest(venueId, day)) }.data

    suspend fun removePlannedVenue(id: Int) = apiCall { api.removePlannedVenue(id) }

    suspend fun favouriteVenues(): List<FavouriteVenue> = apiCall { api.favouriteVenues() }.data

    suspend fun addFavourite(venueId: Int): FavouriteVenue = apiCall { api.addFavourite(venueId) }.data

    suspend fun removeFavourite(venueId: Int) = apiCall { api.removeFavourite(venueId) }

    suspend fun passkeys(): List<Passkey> = apiCall { api.passkeys() }.data

    suspend fun passkeyRegistrationOptions(): PasskeyChallenge = apiCall { api.passkeyRegistrationOptions() }

    /** [credentialJson] is Credential Manager's registrationResponseJson */
    suspend fun registerPasskey(challengeId: String, credentialJson: String, name: String?): Passkey = apiCall {
        api.registerPasskey(PasskeyRegisterRequest(challengeId, AuthRepository.parseObject(credentialJson), name))
    }.data

    suspend fun deletePasskey(id: Int) = apiCall { api.deletePasskey(id) }

    suspend fun sendContactMessage(name: String, email: String, topic: ContactTopic, message: String): String =
        apiCall {
            api.contact(ContactRequest(name.trim(), email.trim(), topic, message.trim(), appVersion))
        }.message

    private val appVersion: String
        get() = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}), Android ${Build.VERSION.RELEASE}"
}
