@file:UseSerializers(LocalDateSerializer::class)

package uk.makemydaylondon.mmd.data.model

import java.time.LocalDate
import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** The interest categories on the profile screen (config/interests.php on the server). */
@Serializable
enum class Interest {
    @SerialName("art") Art,
    @SerialName("museums") Museums,
    @SerialName("theatre") Theatre,
    @SerialName("cinema") Cinema,
    @SerialName("landmarks") Landmarks,
    @SerialName("music") Music,
    @SerialName("sport") Sport,
    @SerialName("special_events") SpecialEvents,
    @SerialName("markets") Markets,
    @SerialName("outdoors") Outdoors;

    val serialName: String get() = serializer().descriptor.getElementName(ordinal)
}

/**
 * GET/PUT /me/profile. Every field is always sent: the server leaves out
 * fields unchanged, and the JSON settings skip values equal to their
 * default, so without this, switching a setting back to its default (off,
 * or no interests) wouldn't be saved.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Profile(
    @EncodeDefault
    @Serializable(with = InterestSetSerializer::class)
    val interests: Set<Interest> = emptySet(),
    @EncodeDefault val onlyMyInterests: Boolean = false,
    @EncodeDefault val emailNewEvents: Boolean = false,
    @EncodeDefault val emailEndingReminders: Boolean = false,
    /** 18:00 the evening before a Day Plan day. On unless turned off (and if the server doesn't say) */
    @EncodeDefault val emailDayPlanReminders: Boolean = true,
)

/** Drops interests this version of the app doesn't know about, instead of failing. */
object InterestSetSerializer : KSerializer<Set<Interest>> {
    private val names = ListSerializer(String.serializer())
    private val byName = Interest.entries.associateBy { it.serialName }
    override val descriptor = names.descriptor
    override fun serialize(encoder: Encoder, value: Set<Interest>) =
        encoder.encodeSerializableValue(names, value.map { it.serialName }.sorted())
    override fun deserialize(decoder: Decoder): Set<Interest> =
        decoder.decodeSerializableValue(names).mapNotNull(byName::get).toSet()
}

/** An event the user has saved. */
@Serializable
data class SavedEvent(
    val eventId: Int,
    /** The old My Day flag, still sent by the server; the Day Plan's planned events replaced it */
    val inMyDay: Boolean = false,
    val savedAt: String = "",
    /** Null if the crawler has since removed the event */
    val event: Event? = null,
    val venue: VenueSummary? = null,
) {
    @Serializable
    data class VenueSummary(
        val id: Int? = null,
        val name: String = "",
        val location: Coordinate = Coordinate(),
    )
}

/** An event in the Day Plan, on a day the user plans to go. An event can be planned on several days. */
@Serializable
data class PlannedEvent(
    val id: Int,
    val day: LocalDate,
    val event: Event,
    val venue: PlannedVenue.VenueSummary? = null,
)

/** A venue the user has favourited. Unlike the Day Plan there's no day, and favourites don't expire. */
@Serializable
data class FavouriteVenue(
    val venueId: Int,
    /** When it was favourited (ISO 8601); the list is newest first */
    val addedAt: String = "",
    val venue: PlannedVenue.VenueSummary? = null,
)

/** A venue in the Day Plan, on the day the user plans to visit. */
@Serializable
data class PlannedVenue(
    val id: Int,
    val day: LocalDate,
    val venue: VenueSummary? = null,
) {
    @Serializable
    data class VenueSummary(
        val id: Int,
        val name: String = "",
        val type: VenueType? = null,
        val website: String? = null,
        val address: List<String> = emptyList(),
        val location: Coordinate = Coordinate(),
    )
}
