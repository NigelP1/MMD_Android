package uk.makemydaylondon.mmd.data.settings

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import uk.makemydaylondon.mmd.di.SettingsStore

/** Small, non-secret preferences. Unlike the session, these are backed up. */
@Singleton
class AppSettings @Inject constructor(@SettingsStore private val store: DataStore<Preferences>) {

    /** False until the welcome tips have been seen or skipped */
    val welcomeSeen: Flow<Boolean> = store.data.map { it[WELCOME_SEEN] ?: false }

    suspend fun setWelcomeSeen() {
        store.edit { it[WELCOME_SEEN] = true }
    }

    /** The updated_at of the news page last shown, so each version is shown once */
    val lastSeenNews: Flow<String> = store.data.map { it[LAST_SEEN_NEWS] ?: "" }

    suspend fun setLastSeenNews(updatedAt: String) {
        store.edit { it[LAST_SEEN_NEWS] = updatedAt }
    }

    private companion object {
        val WELCOME_SEEN = booleanPreferencesKey("welcome_seen")
        val LAST_SEEN_NEWS = stringPreferencesKey("last_seen_news")
    }
}
