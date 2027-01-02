package app.tovvy.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tovvy.R
import app.tovvy.data.Access
import app.tovvy.data.Api
import app.tovvy.data.Auth
import app.tovvy.data.Prefs
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.BrandMoment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** ADR-020: beta phase of the app lifecycle, between sign-in and the privacy notice. */
sealed interface Gate {
    data object Checking : Gate
    data object Failed : Gate
    data object In : Gate
    data class Out(val access: Access) : Gate
}

@Composable
private fun Brandmark() = BrandMoment {
    SoftCard(padding = PaddingValues(vertical = 28.dp), radius = 32.dp) {
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Image(painterResource(R.drawable.tovvy_icon), null, Modifier.size(64.dp))
            Spacer(Modifier.height(12.dp))
            Wordmark(26.dp)
        }
    }
}

/** Shown while the first access check runs, or when it couldn't reach the server. */
@Composable
fun AccessCheck(failed: Boolean, onRetry: () -> Unit) {
    FlowPage(buttons = {
        if (failed) PrimaryButton("Try again", onClick = onRetry, modifier = Modifier.fillMaxWidth())
    }) {
        Brandmark()
        Spacer(Modifier.height(28.dp))
        if (failed) {
            Text("Couldn't reach Tovvy", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(10.dp))
            Text("Check your internet and try again.", style = MaterialTheme.typography.bodyLarge)
        } else {
            CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally).size(28.dp), strokeWidth = 3.dp,
                color = Brand.Ink)
        }
    }
}

/** Signed in with a Google account that isn't on the beta list. Nothing is read or uploaded from here. */
@Composable
fun Waitlist(access: Access, onMyData: () -> Unit, onChanged: (Access) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    val email = access.email

    fun run(label: String, call: (Api) -> Access) {
        busy = label; error = null
        scope.launch {
            runCatching { withContext(Dispatchers.IO) { call(Api(Prefs(ctx))) } }
                .onSuccess { a ->
                    if (!a.approved && label == CHECKING) error = "Not on the list yet. We'll email you when there's a spot."
                    onChanged(a)
                }
                .onFailure { error = "Couldn't reach Tovvy. Check your internet and try again." }
            busy = null
        }
    }

    FlowPage(buttons = {
        error?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp)) }
        if (!access.waitlisted) {
            PrimaryButton("Join the waitlist", enabled = email != null, busy = busy.takeIf { it == JOINING },
                modifier = Modifier.fillMaxWidth(), onClick = { run(JOINING) { it.joinWaitlist() } })
        } else {
            PrimaryButton("I've been invited, check again", busy = busy.takeIf { it == CHECKING },
                modifier = Modifier.fillMaxWidth(), onClick = { run(CHECKING) { it.access() } })
        }
        // QA-61: an account whose invite was removed can still download or delete what's stored
        if (access.has_account) Text("Your invite has ended. Your data is still yours.",
            style = MaterialTheme.typography.bodyMedium, color = Brand.Ink2, modifier = Modifier.padding(bottom = 4.dp))
        if (access.has_account) LinkButton("Download or delete my data", enabled = busy == null, onClick = onMyData)
        if (Auth.required) LinkButton("Use another Google account", enabled = busy == null, onClick = {
            scope.launch { Auth.signOut(ctx) }     // back to sign-in; nothing was stored for this account
        })
    }) {
        Brandmark()
        Spacer(Modifier.height(28.dp))
        if (!access.waitlisted) {
            Text("Tovvy is invite-only for now", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(10.dp))
            Text("The beta is open to a small group while we get it right.", style = MaterialTheme.typography.bodyLarge)
        } else {
            Text("You're on the waitlist", style = MaterialTheme.typography.displayMedium)
            Spacer(Modifier.height(10.dp))
            Text("We'll email you when there's a spot. Then open Tovvy again.", style = MaterialTheme.typography.bodyLarge)
        }
        Spacer(Modifier.height(18.dp))
        Text("Signed in as", style = MaterialTheme.typography.bodyMedium, color = Brand.Ink2)
        Text(email ?: "a Google account without an email", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
        if (!access.waitlisted) {
            Spacer(Modifier.height(6.dp))
            Text("Invited with a different Google account? Switch below.", style = MaterialTheme.typography.bodyMedium, color = Brand.Ink2)
        }
        Spacer(Modifier.height(18.dp))
        Text("Nothing on your phone is read or uploaded until you're in.", style = MaterialTheme.typography.bodyMedium)
    }
}

private const val JOINING = "Joining…"
private const val CHECKING = "Checking…"
