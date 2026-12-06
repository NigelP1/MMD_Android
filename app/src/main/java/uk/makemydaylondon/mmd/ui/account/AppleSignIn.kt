package uk.makemydaylondon.mmd.ui.account

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.content.edit
import androidx.core.net.toUri
import java.net.URLEncoder
import java.security.MessageDigest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import uk.makemydaylondon.mmd.BuildConfig

/** What came back from Apple's sign-in page */
sealed interface AppleResult {
    /** Send these to the server with the raw [nonce]; the name only comes the first time */
    data class Token(
        val identityToken: String,
        val authorizationCode: String?,
        val nonce: String,
        val firstName: String?,
        val lastName: String?,
    ) : AppleResult
    /** The person closed or cancelled Apple's page */
    data object Cancelled : AppleResult
    data object Failed : AppleResult
}

/**
 * Sign in with Apple through Apple's web flow, as Apple has no Android SDK.
 *
 * [start] opens Apple's page in a Custom Tab. Apple posts the result to the
 * server's return URL, which hands it to [AppleCallbackActivity] through a
 * mapmyday-apple:// link, and that calls [handleCallback]. The result then
 * waits in [results] for the login form.
 *
 * The state and raw nonce are kept in preferences, not memory, in case
 * Android stops the app while Apple's page is open. A callback whose state
 * doesn't match the one we started is ignored.
 */
object AppleSignIn {
    private const val PREFS = "apple_sign_in"
    private const val KEY_STATE = "state"
    private const val KEY_NONCE = "nonce"
    private const val KEY_STARTED_AT = "started_at"
    private const val AUTHORIZE_URL = "https://appleid.apple.com/auth/authorize"

    /** Apple's page shouldn't take longer than this */
    private const val MAX_AGE_MS = 15 * 60 * 1000L

    private val _results = MutableStateFlow<AppleResult?>(null)
    val results: StateFlow<AppleResult?> = _results.asStateFlow()

    fun consume() {
        _results.value = null
    }

    /** Opens Apple's sign-in page. [context] should be an Activity, so the tab is in the app's task. */
    fun start(context: Context) {
        val state = GoogleSignIn.newNonce()
        val nonce = GoogleSignIn.newNonce()
        prefs(context).edit {
            putString(KEY_STATE, state)
            putString(KEY_NONCE, nonce)
            putLong(KEY_STARTED_AT, System.currentTimeMillis())
        }
        val uri = authorizeUrl(BuildConfig.APPLE_SERVICES_ID, BuildConfig.APPLE_REDIRECT_URI, state, nonce).toUri()
        try {
            CustomTabsIntent.Builder().build().launchUrl(context, uri)
        } catch (_: ActivityNotFoundException) {
            try {
                context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            } catch (_: ActivityNotFoundException) {
                _results.value = AppleResult.Failed
            }
        }
    }

    /** The mapmyday-apple://callback link from the server */
    fun handleCallback(context: Context, uri: Uri) {
        val prefs = prefs(context)
        val state = prefs.getString(KEY_STATE, null)
        val nonce = prefs.getString(KEY_NONCE, null)
        val startedAt = prefs.getLong(KEY_STARTED_AT, 0L)
        val params = uri.queryParameterNames.associateWith { uri.getQueryParameter(it).orEmpty() }
        val result = parseCallback(params, state, nonce, fresh = System.currentTimeMillis() - startedAt in 0..MAX_AGE_MS)
            ?: return
        prefs.edit { clear() }
        _results.value = result
    }

    /** Apple's authorize URL: name and email, posted back to [redirectUri] with the hashed [nonce] in the token */
    internal fun authorizeUrl(clientId: String, redirectUri: String, state: String, nonce: String): String {
        val params = linkedMapOf(
            "client_id" to clientId,
            "redirect_uri" to redirectUri,
            "response_type" to "code id_token",
            "response_mode" to "form_post",
            "scope" to "name email",
            "state" to state,
            "nonce" to sha256Hex(nonce),
        )
        return AUTHORIZE_URL + "?" + params.entries.joinToString("&") { (key, value) -> "$key=${encode(value)}" }
    }

    /**
     * The callback's [params], or null to ignore it: it isn't for the
     * sign-in we started (or none was started).
     */
    internal fun parseCallback(params: Map<String, String>, expectedState: String?, nonce: String?, fresh: Boolean): AppleResult? {
        if (expectedState == null || nonce == null || params["state"] != expectedState) return null
        if (!fresh) return AppleResult.Failed
        params["error"]?.let { error ->
            return if (error == "user_cancelled_authorize") AppleResult.Cancelled else AppleResult.Failed
        }
        val identityToken = params["id_token"]?.takeIf { it.isNotEmpty() } ?: return AppleResult.Failed
        val name = params["user"]?.let(::nameOf)
        return AppleResult.Token(
            identityToken = identityToken,
            authorizationCode = params["code"]?.takeIf { it.isNotEmpty() },
            nonce = nonce,
            firstName = name?.first,
            lastName = name?.second,
        )
    }

    /** Apple's "user" JSON, sent the first time only: {"name":{"firstName":…,"lastName":…},"email":…} */
    private fun nameOf(userJson: String): Pair<String?, String?>? = runCatching {
        val name = Json.parseToJsonElement(userJson).jsonObject["name"] as? JsonObject ?: return null
        fun part(key: String) = name[key]?.jsonPrimitive?.content?.trim()?.takeIf { it.isNotEmpty() }
        part("firstName") to part("lastName")
    }.getOrNull()

    private fun sha256Hex(value: String): String =
        MessageDigest.getInstance("SHA-256").digest(value.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Spaces as %20, which Apple expects, not + */
    private fun encode(value: String) = URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
