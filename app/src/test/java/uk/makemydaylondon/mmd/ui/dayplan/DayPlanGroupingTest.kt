package uk.makemydaylondon.mmd.ui.dayplan

import com.google.common.truth.Truth.assertThat
import java.time.LocalDate
import org.junit.Test
import uk.makemydaylondon.mmd.data.model.Event
import uk.makemydaylondon.mmd.data.model.PlannedEvent
import uk.makemydaylondon.mmd.data.model.PlannedVenue

class DayPlanGroupingTest {

    private val today = LocalDate.of(2026, 11, 12)

    private fun event(id: Int, day: LocalDate) =
        PlannedEvent(id = id, day = day, event = Event(id = 100 + id, venueId = 1, startsOn = today.minusDays(5), endsOn = today.plusDays(30)))

    private fun venue(id: Int, day: LocalDate) = PlannedVenue(id = id, day = day, venue = PlannedVenue.VenueSummary(id = 100 + id))

    @Test
    fun groupsEventsAndVenuesByPlannedDaySoonestFirst() {
        val groups = DayPlanViewModel.group(
            events = listOf(event(1, today.plusDays(2)), event(2, today)),
            venues = listOf(venue(10, today.plusDays(2)), venue(11, today.plusDays(1))),
            today = today,
        )
        assertThat(groups.map { it.day }).containsExactly(today, today.plusDays(1), today.plusDays(2)).inOrder()
        assertThat(groups[0].events.map { it.id }).containsExactly(2)
        assertThat(groups[1].venues.map { it.id }).containsExactly(11)
        assertThat(groups[2].events.map { it.id }).containsExactly(1)
        assertThat(groups[2].venues.map { it.id }).containsExactly(10)
    }

    @Test
    fun anEventPlannedOnSeveralDaysAppearsOnEachAndPastDaysAreLeftOut() {
        val groups = DayPlanViewModel.group(
            events = listOf(event(1, today), event(2, today.plusDays(3)), event(3, today.minusDays(1))),
            venues = listOf(venue(10, today.minusDays(1))),
            today = today,
        )
        assertThat(groups.map { it.day }).containsExactly(today, today.plusDays(3)).inOrder()
        assertThat(groups.flatMap { it.venues }).isEmpty()
    }
}
