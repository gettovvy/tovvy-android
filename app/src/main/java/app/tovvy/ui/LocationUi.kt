package app.tovvy.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.unit.dp
import app.tovvy.data.Api
import app.tovvy.data.Prefs
import app.tovvy.places.Places
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A-4 copy, GTM/QA approved (handoff 09, 37). */
const val LOCATION_WHY = "Tovvy saves the spot when you pay, and you give it a name, like \"Chai ki tapri\". Tovvy never sends " +
    "your location to a maps service."
const val AUTO_WHY = "Saves the spot when a payment arrives, without a tap. Needs Android's 'Allow all the time'."

/** Shared state + actions for the location switches (Home card and Account). */
class LocationController(private val ctx: android.content.Context) {
    private val prefs = Prefs(ctx)
    var on by mutableStateOf(prefs.locationOn && Places.foregroundGranted(ctx))
    var auto by mutableStateOf(prefs.autoTag && Places.backgroundGranted(ctx))
    var error by mutableStateOf<String?>(null)

    suspend fun enable(): Boolean = runCatching {
        withContext(Dispatchers.IO) { Api(prefs).consent(prefs.consentedVersion ?: "", true, "location") }
    }.onSuccess { prefs.locationOn = true; prefs.locationAsked = true; on = true }
        .onFailure { error = friendly(it) }.isSuccess

    suspend fun disable() = runCatching {
        withContext(Dispatchers.IO) { Api(prefs).consent(prefs.consentedVersion ?: "", false, "location") }
    }.onSuccess { prefs.locationOn = false; prefs.autoTag = false; on = false; auto = false }
        .onFailure { error = friendly(it) }

    fun updateAuto(v: Boolean) { prefs.autoTag = v; auto = v }
}

@Composable
fun rememberLocationController(): LocationController {
    val ctx = LocalContext.current
    return remember { LocationController(ctx) }
}

/** Launchers: foreground permission -> consent; then optional background for automatic tagging. */
@Composable
fun locationLaunchers(c: LocationController): Pair<() -> Unit, () -> Unit> {
    val scope = rememberCoroutineScope()
    val fg = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { res ->
        if (res.values.any { it }) scope.launch { c.enable() } else c.error = "Location permission wasn't given."
    }
    val bg = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> c.updateAuto(ok) }
    val askFg = { fg.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)) }
    val askBg = {
        if (Build.VERSION.SDK_INT >= 29) bg.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) else c.updateAuto(true)
    }
    return askFg to askBg
}

/** One-time, dismissible Home card, only for people who skipped it in onboarding. */
@Composable
fun LocationPromptCard() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var hidden by remember { mutableStateOf(prefs.locationAsked || prefs.locationOn) }
    if (hidden) return
    val c = rememberLocationController()
    val (askFg, _) = locationLaunchers(c)
    if (c.on) { hidden = true; return }
    androidx.compose.foundation.layout.Spacer(Modifier.padding(top = 14.dp))
    SoftCard(padding = androidx.compose.foundation.layout.PaddingValues(18.dp)) {
        Eyebrow("Optional")
        Text("Save where you pay?", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(top = 4.dp))
        Text(LOCATION_WHY, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 4.dp, bottom = 12.dp))
        c.error?.let { Text(it, color = app.tovvy.ui.theme.Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            PrimaryButton("Turn on", askFg, small = true)
            LinkButton("Not now", { prefs.locationAsked = true; hidden = true }, underline = false)
        }
    }
}

/** Account rows: location on/off, automatic tagging on/off. */
@Composable
fun LocationSettings() {
    val scope = rememberCoroutineScope()
    val c = rememberLocationController()
    val (askFg, askBg) = locationLaunchers(c)
    SwitchRow("Save where you pay", "Once per payment, when you tap Tovvy's notification or open the app soon after.", c.on) {
        if (it) askFg() else scope.launch { c.disable() }
    }
    if (c.on) {
        Divider()
        SwitchRow("Tag automatically", AUTO_WHY, c.auto) { if (it) askBg() else c.updateAuto(false) }
    }
    c.error?.let { Text(it, color = app.tovvy.ui.theme.Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium) }
}
