package uk.makemydaylondon.mmd.ui.dayplan

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import java.util.Locale
import org.junit.Test
import uk.makemydaylondon.mmd.data.model.Event
import uk.makemydaylondon.mmd.data.model.PlannedEvent
import uk.makemydaylondon.mmd.data.model.PlannedVenue
import uk.makemydaylondon.mmd.ui.common.Formatter

class DayPlanShareTest {

    // What DateFormat.getBestDateTimePattern gives for en-GB
    private val patterns = mapOf("EEEdMMM" to "EEE d MMM", "dMMM" to "d MMM", "dMMMy" to "d MMM y", "Hm" to "HH:mm", "EEEEdMMMM" to "EEEE d MMMM")
    private val day = LocalDate.of(2026, 12, 5)
    private val share = DayPlanShare(
        Formatter(Locale.UK, is24Hour = true, today = day) { patterns.getValue(it) },
        DayPlanShare.Words("My Day Plan", { "My Day Plan for $it" }, "Planned with MapMyDay"),
    )

    private val stMartins = PlannedVenue.VenueSummary(id = 1, name = "St Martin's")
    private val concert = PlannedEvent(
        id = 1, day = day, venue = stMartins,
        event = Event(id = 2, venueId = 1, title = "Carols", startsOn = day, endsOn = day, startTime = "19:30"),
    )
    private val skyGarden = PlannedVenue(
        id = 3, day = day,
        venue = PlannedVenue.VenueSummary(
            id = 2, name = "Sky Garden", website = "https://skygarden.london/",
            address = listOf("20 Fenchurch Street", "London", "EC3M 3BY"),
        ),
    )
    private val nextDay = PlannedEvent(
        id = 4, day = day.plusDays(1), venue = stMartins,
        event = Event(id = 5, venueId = 1, title = "Organ recital", startsOn = day, endsOn = day.plusDays(1), moreInfoUrl = "https://smitf.org/organ"),
    )

    @Test
    fun sharesADaysPlanAsText() {
        assertThat(share.text(day, listOf(concert, nextDay), listOf(skyGarden))).isEqualTo(
            """
            My Day Plan for Saturday 5 December

            • 19:30 Carols
              St Martin's
            • Sky Garden
              20 Fenchurch Street, London, EC3M 3BY
              https://skygarden.london/

            Planned with MapMyDay
            """.trimIndent(),
        )
    }

    @Test
    fun sharesEveryDaySoonestFirst() {
        assertThat(share.text(listOf(day, day.plusDays(1)), listOf(concert, nextDay), listOf(skyGarden))).isEqualTo(
            """
            My Day Plan

            Saturday 5 December
            • 19:30 Carols
              St Martin's
            • Sky Garden
              20 Fenchurch Street, London, EC3M 3BY
              https://skygarden.london/

            Sunday 6 December
            • Organ recital
              St Martin's
              https://smitf.org/organ

            Planned with MapMyDay
            """.trimIndent(),
        )
    }
}
