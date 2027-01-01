package app.tovvy.data

import android.app.Activity
import android.content.Context
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import android.util.Log
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.google.firebase.FirebaseNetworkException
import app.tovvy.BuildConfig
import com.google.android.gms.tasks.Task
import com.google.android.gms.tasks.Tasks
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import app.tovvy.push.Push
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** A-1: Google sign-in through Credential Manager, exchanged for a Firebase ID token the server verifies. */
object Auth {
    /** Debug builds talk to a TOVVY_ENV=dev server with dev tokens and never need Firebase. */
    val required get() = !BuildConfig.DEV_AUTH
    val configured get() = BuildConfig.FB_APP_ID.isNotEmpty()

    fun init(context: Context) {
        if (!configured || FirebaseApp.getApps(context).isNotEmpty()) return
        FirebaseApp.initializeApp(
            context,
            FirebaseOptions.Builder()
                .setProjectId(BuildConfig.FB_PROJECT_ID)
                .setApplicationId(BuildConfig.FB_APP_ID)
                .setApiKey(BuildConfig.FB_API_KEY)
                .setGcmSenderId(BuildConfig.FB_PROJECT_NUMBER)
                .build(),
        )
    }

    /** Calls back on every sign-in/out; returns the unregister function. */
    fun observe(onChange: (Boolean) -> Unit): () -> Unit {
        if (!configured) return {}
        val auth = FirebaseAuth.getInstance()
        val l = FirebaseAuth.AuthStateListener { onChange(it.currentUser != null) }
        auth.addAuthStateListener(l)
        return { auth.removeAuthStateListener(l) }
    }

    val signedIn get() = configured && FirebaseAuth.getInstance().currentUser != null
    val uid: String? get() = if (configured) FirebaseAuth.getInstance().currentUser?.uid else null
    val email: String? get() = if (configured) FirebaseAuth.getInstance().currentUser?.email else null

    sealed interface Result {
        data object Ok : Result
        data object Cancelled : Result
        data class Failed(val message: String) : Result
    }

    /** Must run with an Activity: Credential Manager shows the account sheet over it. */
    suspend fun signIn(activity: Activity): Result {
        if (!configured) return Result.Failed("Sign-in isn't set up in this build.")
        return try {
            val option = GetSignInWithGoogleOption.Builder(BuildConfig.FB_WEB_CLIENT_ID).build()
            val response = CredentialManager.create(activity)
                .getCredential(activity, GetCredentialRequest.Builder().addCredentialOption(option).build())
            val cred = response.credential
            if (cred !is CustomCredential || cred.type != GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
                return Result.Failed("Unexpected sign-in response.")
            }
            val google = GoogleIdTokenCredential.createFrom(cred.data)
            FirebaseAuth.getInstance()
                .signInWithCredential(GoogleAuthProvider.getCredential(google.idToken, null)).await()
            Prefs(activity).holderName = google.displayName ?: FirebaseAuth.getInstance().currentUser?.displayName
            Result.Ok
        } catch (_: GetCredentialCancellationException) {
            Result.Cancelled
        } catch (_: NoCredentialException) {
            Result.Failed("No Google account on this phone. Add one in Settings → Accounts, then try again.")
        } catch (e: GetCredentialException) {
            // `type` is a stable string (class names are obfuscated in release); messages never contain tokens.
            Log.w("TovvyAuth", "getCredential failed: ${e.type}: ${e.errorMessage}")
            Result.Failed("Couldn't sign in (${e.type.substringAfterLast('.')}). Try again.")
        } catch (e: FirebaseNetworkException) {
            Result.Failed("No connection. Check your internet and try again.")
        } catch (e: Exception) {
            Log.w("TovvyAuth", "sign-in failed: ${e.javaClass.name}")
            // Never surface tokens; the class name is enough to diagnose.
            Result.Failed("Couldn't sign in (${e.javaClass.simpleName}). Check your connection and try again.")
        }
    }

    /** Drops the unsent queue too, so nothing captured under one account is uploaded under the next. */
    suspend fun signOut(context: Context) {
        if (!configured) return
        withContext(Dispatchers.IO) { Push.unregister(context) }   // stop pushes to this phone for the old account
        TovvyDb.get(context).pending().clear()
        Beta.signedOut(Prefs(context))                              // next account must pass the beta check itself
        FirebaseAuth.getInstance().signOut()
        runCatching { CredentialManager.create(context).clearCredentialState(ClearCredentialStateRequest()) }
    }

    /**
     * Blocking: called from API code that already runs on IO/worker threads. The SDK caches the token and refreshes
     * it close to expiry. Throws ApiException(401) when signed out so workers back off and keep queued events.
     */
    fun idToken(forceRefresh: Boolean = false): String {
        val user = (if (configured) FirebaseAuth.getInstance().currentUser else null)
            ?: throw ApiException(401, "sign_in_required")
        return try {
            Tasks.await(user.getIdToken(forceRefresh), 20, TimeUnit.SECONDS).token
                ?: throw ApiException(401, "sign_in_required")
        } catch (e: ApiException) {
            throw e
        } catch (e: Exception) {
            throw java.io.IOException("token refresh failed", e)   // network-ish: retry later
        }
    }
}

private suspend fun <T> Task<T>.await(): T = suspendCancellableCoroutine { cont ->
    addOnCompleteListener { t ->
        val e = t.exception
        if (e != null) cont.resumeWithException(e)
        else if (t.isCanceled) cont.cancel()
        else cont.resume(t.result)
    }
}
