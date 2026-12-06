package uk.makemydaylondon.mmd.ui.account

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class AppleSignInTest {

    @Test
    fun authorizeUrlAsksForNameAndEmailPostedToTheServerWithTheHashedNonce() {
        val url = AppleSignIn.authorizeUrl("uk.example.signin", "https://api.example.uk/auth/apple/callback", "st/ate", "abc")

        assertThat(url).isEqualTo(
            "https://appleid.apple.com/auth/authorize?client_id=uk.example.signin" +
                "&redirect_uri=https%3A%2F%2Fapi.example.uk%2Fauth%2Fapple%2Fcallback" +
                "&response_type=code%20id_token&response_mode=form_post&scope=name%20email&state=st%2Fate" +
                // SHA-256 of "abc"
                "&nonce=ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
        )
    }

    @Test
    fun firstSignInCarriesTheNameAndCode() {
        val result = AppleSignIn.parseCallback(
            mapOf(
                "state" to "s1",
                "id_token" to "a.b.c",
                "code" to "c0de",
                "user" to """{"name":{"firstName":" Ada ","lastName":"Lovelace"},"email":"ada@example.com"}""",
            ),
            expectedState = "s1",
            nonce = "raw-nonce",
            fresh = true,
        )

        assertThat(result).isEqualTo(AppleResult.Token("a.b.c", "c0de", "raw-nonce", "Ada", "Lovelace"))
    }

    @Test
    fun laterSignInsHaveNoName() {
        val result = AppleSignIn.parseCallback(mapOf("state" to "s1", "id_token" to "a.b.c"), "s1", "n", fresh = true)

        assertThat(result).isEqualTo(AppleResult.Token("a.b.c", null, "n", null, null))
    }

    @Test
    fun anUnreadableNameIsLeftOut() {
        val result = AppleSignIn.parseCallback(mapOf("state" to "s1", "id_token" to "t", "user" to "not json"), "s1", "n", fresh = true)

        assertThat(result).isEqualTo(AppleResult.Token("t", null, "n", null, null))
    }

    @Test
    fun cancellingIsNotAFailure() {
        assertThat(AppleSignIn.parseCallback(mapOf("state" to "s1", "error" to "user_cancelled_authorize"), "s1", "n", fresh = true))
            .isEqualTo(AppleResult.Cancelled)
        assertThat(AppleSignIn.parseCallback(mapOf("state" to "s1", "error" to "invalid_request"), "s1", "n", fresh = true))
            .isEqualTo(AppleResult.Failed)
    }

    @Test
    fun aCallbackForAnotherSignInIsIgnored() {
        assertThat(AppleSignIn.parseCallback(mapOf("state" to "other", "id_token" to "t"), "s1", "n", fresh = true)).isNull()
        assertThat(AppleSignIn.parseCallback(mapOf("id_token" to "t"), "s1", "n", fresh = true)).isNull()
        assertThat(AppleSignIn.parseCallback(mapOf("state" to "s1", "id_token" to "t"), null, null, fresh = true)).isNull()
    }

    @Test
    fun aStaleOrIncompleteResultFails() {
        assertThat(AppleSignIn.parseCallback(mapOf("state" to "s1", "id_token" to "t"), "s1", "n", fresh = false))
            .isEqualTo(AppleResult.Failed)
        assertThat(AppleSignIn.parseCallback(mapOf("state" to "s1", "code" to "c"), "s1", "n", fresh = true))
            .isEqualTo(AppleResult.Failed)
    }
}
