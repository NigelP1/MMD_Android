package uk.makemydaylondon.mmd.ui.account

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import uk.makemydaylondon.mmd.MainActivity

/**
 * Receives Sign in with Apple's result (mapmyday-apple://callback, from the
 * server's return URL), passes it to [AppleSignIn], and goes back to the
 * app. Clearing to [MainActivity] also closes Apple's page in the Custom Tab.
 */
class AppleCallbackActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        intent?.data?.let { AppleSignIn.handleCallback(this, it) }
        startActivity(
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
