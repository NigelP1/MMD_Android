package uk.makemydaylondon.mmd.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import uk.makemydaylondon.mmd.data.model.NewsItem
import uk.makemydaylondon.mmd.data.network.ApiException
import uk.makemydaylondon.mmd.data.repository.VenueRepository
import uk.makemydaylondon.mmd.data.settings.AppSettings

/** App-wide UI state: whether the welcome tips are showing, and news to show. */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val settings: AppSettings,
    private val venues: VenueRepository,
) : ViewModel() {

    private val requested = MutableStateFlow(false)

    /** Null until the setting has loaded; true on first launch or when asked for from Info */
    val showWelcome: StateFlow<Boolean?> = combine(settings.welcomeSeen, requested) { seen, asked -> !seen || asked }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun showWelcomeAgain() {
        requested.value = true
    }

    /** The news page to open now; the screen opens it, then calls [newsShown] */
    private val _newsToShow = MutableStateFlow<NewsItem?>(null)
    val newsToShow: StateFlow<NewsItem?> = _newsToShow.asStateFlow()

    /**
     * Shows the news page once each time it's updated: called at launch and
     * whenever the app comes back. Not over the welcome tips on first launch
     * (it's still in Info, and shows the next time the app comes back).
     */
    fun checkForNews() {
        viewModelScope.launch {
            val latest = try {
                venues.news()
            } catch (_: ApiException) {
                return@launch
            }
            // Wait for the saved setting, so first launch counts as showing the tips
            val welcomeShowing = showWelcome.first { it != null } == true
            if (shouldShowNews(latest, welcomeShowing, settings.lastSeenNews.first()) && _newsToShow.value == null) {
                settings.setLastSeenNews(latest!!.updatedAt)
                _newsToShow.value = latest
            }
        }
    }

    fun newsShown() {
        _newsToShow.value = null
    }

    fun welcomeDone() {
        requested.value = false
        viewModelScope.launch { settings.setWelcomeSeen() }
    }
}

/** True when there's news, it isn't the version last shown, and the welcome tips aren't showing */
internal fun shouldShowNews(latest: NewsItem?, welcomeShowing: Boolean, lastSeen: String): Boolean =
    latest != null && latest.updatedAt.isNotEmpty() && latest.updatedAt != lastSeen && !welcomeShowing

