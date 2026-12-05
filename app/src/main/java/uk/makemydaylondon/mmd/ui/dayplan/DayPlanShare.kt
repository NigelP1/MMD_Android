package uk.makemydaylondon.mmd.ui.dayplan

import java.time.LocalDate
import uk.makemydaylondon.mmd.data.model.PlannedEvent
import uk.makemydaylondon.mmd.data.model.PlannedVenue
import uk.makemydaylondon.mmd.ui.common.Formatter

/**
 * The Day Plan as text to share in Messages, WhatsApp, email and so on:
 * readable without the app, with each event's or venue's website.
 */
class DayPlanShare(private val formatter: Formatter, private val words: Words) {

    /** The translated words, so this can be tested without Android resources */
    data class Words(
        /** "My Day Plan" */
        val title: String,
        /** "My Day Plan for Saturday 5 December" */
        val titleForDay: (day: String) -> String,
        /** "Planned with MapMyDay" */
        val footer: String,
    )

    /** One day's plan: a heading for the day, then its events and venues. */
    fun text(day: LocalDate, events: List<PlannedEvent>, venues: List<PlannedVenue>): String =
        listOf(words.titleForDay(formatter.longDay(day)), items(day, events, venues), words.footer).joinToString("\n\n")

    /** Every planned day, soonest first. */
    fun text(days: List<LocalDate>, events: List<PlannedEvent>, venues: List<PlannedVenue>): String {
        val sections = days.map { day -> formatter.longDay(day) + "\n" + items(day, events, venues) }
        return (listOf(words.title) + sections + words.footer).joinToString("\n\n")
    }

    /** Events first (in time order), then venues, as in the Day Plan tab. */
    private fun items(day: LocalDate, events: List<PlannedEvent>, venues: List<PlannedVenue>): String =
        (events.filter { it.day == day }.map(::eventItem) + venues.filter { it.day == day }.mapNotNull(::venueItem))
            .joinToString("\n")

    /**
     * • 19:30 – 22:00 Jazz night
     *   Polish Jazz Cafe Posk
     *   https://…
     */
    private fun eventItem(planned: PlannedEvent): String {
        val event = planned.event
        val first = listOfNotNull(formatter.times(event), event.title).joinToString(" ")
        return bullet(first, listOf(planned.venue?.name, event.moreInfoUrl ?: planned.venue?.website))
    }

    /**
     * • Sky Garden
     *   20 Fenchurch Street, London, EC3M 3BY
     *   https://…
     */
    private fun venueItem(planned: PlannedVenue): String? {
        val venue = planned.venue ?: return null
        return bullet(venue.name, listOf(venue.address.takeIf { it.isNotEmpty() }?.joinToString(", "), venue.website))
    }

    private fun bullet(first: String, details: List<String?>): String =
        (listOf("• $first") + details.filterNotNull().filter { it.isNotBlank() }.map { "  $it" }).joinToString("\n")
}
