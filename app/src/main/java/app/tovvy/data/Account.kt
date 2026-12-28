package app.tovvy.data

import android.content.Context
import androidx.core.app.NotificationManagerCompat
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import app.tovvy.ui.AppState
import com.google.android.gms.tasks.Tasks
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.messaging.FirebaseMessaging
import java.util.concurrent.TimeUnit

/** P-01 client side. Blocking calls: run on IO. */
object Account {
    fun grantConsent(ctx: Context, version: String) {
        Api(Prefs(ctx)).consent(version, true)
        Prefs(ctx).apply {
            // First consent may backfill the last 3 days; a re-consent must not pick up the withdrawn period.
            if (smsWatermarkMs > 0) smsWatermarkMs = System.currentTimeMillis()
            consentedVersion = version; capturePaused = false
        }
    }

    /** Stop capture and drop anything not yet uploaded: it was captured under a consent that no longer holds. */
    suspend fun withdrawConsent(ctx: Context) {
        val prefs = Prefs(ctx)
        Api(prefs).consent(prefs.consentedVersion ?: "", false)
        prefs.capturePaused = true
        prefs.smsWatermarkMs = System.currentTimeMillis()
        prefs.consentedVersion = null
        TovvyDb.get(ctx).pending().clear()
    }

    /** After the server confirmed deletion: remove every trace from this phone. */
    suspend fun wipeLocal(ctx: Context) {
        TovvyDb.get(ctx).pending().clear()
        Prefs(ctx).clearAll()                      // also rotates the install's device id
        NotificationManagerCompat.from(ctx).cancelAll()
        if (Auth.configured) {
            runCatching { Tasks.await(FirebaseMessaging.getInstance().deleteToken(), 10, TimeUnit.SECONDS) }
            FirebaseAuth.getInstance().signOut()
            runCatching { CredentialManager.create(ctx).clearCredentialState(ClearCredentialStateRequest()) }
        }
    }

    fun resetGates() { AppState.consented = false; AppState.onboarded = false }
}
