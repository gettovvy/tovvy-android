package app.tovvy.data

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable

/** ADR-020: GET /v1/access. [email] is the verified Google email the server saw for this sign-in. */
@Serializable data class Access(val access: String, val email: String? = null, val waitlisted: Boolean = false,
                               val has_account: Boolean = false) {
    val approved get() = access == "approved"
}

/** ADR-020 beta gate, phone side. The server is authoritative: this only mirrors its answer. */
object Beta {
    /** Set by the UI; called (from any thread) when the server says this account is not invited. */
    @Volatile var onNotInvited: (() -> Unit)? = null

    /** Remembered so an invited user opening the app offline is not stuck on a check screen. */
    fun approved(prefs: Prefs, uid: String?) = uid != null && prefs.approvedUid == uid

    fun remember(prefs: Prefs, uid: String?, a: Access) {
        prefs.approvedUid = if (a.approved) uid else null
        prefs.betaChecked = true
    }

    /** An install from before the allowlist that had consented: trusted until its first access answer. */
    fun legacy(prefs: Prefs) = !prefs.betaChecked && prefs.consentedVersion != null

    /** Capture (SMS, notifications, inbox scan) runs only for an account the server said is invited. */
    fun captureAllowed(prefs: Prefs) = !prefs.capturePaused && (prefs.approvedUid != null || legacy(prefs))

    fun signedOut(prefs: Prefs) { prefs.approvedUid = null; prefs.betaChecked = true }

    /** Invite removed (or never given): stop capture and drop the unsent queue, it will never be accepted. */
    fun notInvited(prefs: Prefs) {
        prefs.approvedUid = null
        prefs.betaChecked = true
        if (prefs.consentedVersion != null) {
            prefs.capturePaused = true
            prefs.consentedVersion = null
        }
        runCatching { runBlocking { TovvyDb.get(prefs.context).pending().clear() } }   // called on IO threads
        onNotInvited?.invoke()
    }
}
