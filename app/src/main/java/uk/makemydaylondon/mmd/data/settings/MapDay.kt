package uk.makemydaylondon.mmd.data.settings

import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import uk.makemydaylondon.mmd.data.model.London

/**
 * The day chosen on the Explore map. Search starts its event results from
 * it, so searching after picking Saturday finds what's on from Saturday.
 */
@Singleton
class MapDay @Inject constructor() {
    private val _day = MutableStateFlow(London.today())
    val day: StateFlow<LocalDate> = _day.asStateFlow()

    fun set(day: LocalDate) {
        _day.value = day
    }
}
