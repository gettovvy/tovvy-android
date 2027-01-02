package app.tovvy.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.tovvy.BuildConfig
import app.tovvy.data.Account
import app.tovvy.data.Api
import app.tovvy.data.Auth
import app.tovvy.data.Prefs
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.ThemeMode
import app.tovvy.work.captureState
import app.tovvy.work.sendHeartbeat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun SettingRow(title: String, sub: String? = null, color: Color = Brand.Ink, onClick: (() -> Unit)? = null,
               trailing: @Composable (() -> Unit)? = { if (onClick != null) Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = Brand.Ink2) }) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = color)
            sub?.let { Muted(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize)) }
        }
        trailing?.invoke()
    }
}

@Composable
fun SwitchRow(title: String, sub: String?, checked: Boolean, onChange: (Boolean) -> Unit) {
    // QA-16: the whole row toggles; the label is the accessible name.
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange)
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            sub?.let { Muted(it, style = MaterialTheme.typography.bodyMedium.copy(fontSize = MaterialTheme.typography.bodySmall.fontSize)) }
        }
        Switch(checked, null, colors = SwitchDefaults.colors(checkedTrackColor = Brand.Primary, checkedThumbColor = Brand.OnPrimary,
            uncheckedTrackColor = Brand.Bg, uncheckedBorderColor = Brand.Outline, uncheckedThumbColor = Brand.Outline))
    }
}

/** P-01 + capture controls (handoff 37): reached from the Home avatar. */
@Composable
fun AccountScreen() {
    val ctx = LocalContext.current
    val snack = LocalSnack.current
    val scope = rememberCoroutineScope()
    val prefs = remember { Prefs(ctx) }
    var confirm by remember { mutableStateOf<String?>(null) }      // "withdraw" | "delete"
    var busy by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf(false) }
    var paused by remember { mutableStateOf(prefs.capturePaused) }
    var refresh by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { refresh++ } }
    val (listener, sms, _) = remember(refresh) { captureState(ctx) }
    val saveExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true; snack.show("Preparing your export…")
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val data = Api(prefs).exportJson()
                    ctx.contentResolver.openOutputStream(uri)!!.use { it.write(data.toByteArray()) }
                }
            }.onSuccess { snack.show("Export saved.") }.onFailure { snack.show(friendly(it)) }
            busy = false
        }
    }
    val name = prefs.holderName ?: "You"

    Column {
        TopBar("Account", onBack = { AppState.pop() })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(name, 56.dp)
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(name, style = MaterialTheme.typography.titleLarge)
                    if (Auth.required) Muted(Auth.email ?: "Signed in")
                }
            }

            SectionHeader("Capture")
            TovvyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
                if (AppState.consented) {
                    SwitchRow("Pause capture", "Tovvy stops reading new alerts. Payments while paused won't show.", paused) {
                        paused = it; prefs.capturePaused = it
                        prefs.smsWatermarkMs = System.currentTimeMillis()   // never backfill a paused period
                        scope.launch { withContext(Dispatchers.IO) { runCatching { sendHeartbeat(ctx) } }; AppState.changed() }
                    }
                    Divider()
                }
                SettingRow("Notification access", if (listener) "On" else "Off · Tovvy can't see payment apps", onClick = { openNotificationAccess(ctx) })
                if (BuildConfig.SMS_CAPTURE) {
                    Divider()
                    SettingRow("Bank SMS", if (sms == true) "On" else "Off · bank SMS aren't seen", onClick = { openAppSettings(ctx) })
                }
                Divider()
                SettingRow("Keep Tovvy running", "Set battery to Unrestricted so alerts aren't missed", onClick = { openAppSettings(ctx) })
            }

            if (AppState.consented) {
                SectionHeader("Places")
                TovvyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) { LocationSettings() }
            }

            SectionHeader("Your data")
            TovvyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
                SettingRow("Export my data", "Download a copy of your Tovvy data (.json)",
                    onClick = { if (!busy) saveExport.launch("tovvy-export.json") })
                Divider()
                SettingRow("Privacy notice", prefs.consentedVersion?.let { "Version $it" } ?: "What Tovvy reads and keeps", onClick = { notice = true })
                if (AppState.consented) {
                    Divider()
                    SettingRow("Withdraw consent", "Tovvy stops reading alerts. Stored data stays until you delete.",
                        onClick = { if (!busy) confirm = "withdraw" })
                } else {
                    Divider()
                    SettingRow("Start Tovvy again", "Read the notice and turn capture back on", onClick = { AppState.pop(); AppState.restarting = true })
                }
                Divider()
                SettingRow("Delete my account", "Erased now; backups clear within about a month", color = Brand.GuavaDeep,
                    onClick = { if (!busy) confirm = "delete" })
            }

            SectionHeader("Appearance")
            TovvyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
                SettingRow("Theme", themeLabel(AppState.themeMode), onClick = { picker = true })
            }

            SectionHeader("About")
            TovvyCard(padding = PaddingValues(horizontal = 16.dp, vertical = 2.dp)) {
                SettingRow("Version", BuildConfig.VERSION_NAME, trailing = null)
            }
            Spacer(Modifier.height(20.dp))
            if (Auth.required) SecondaryButton("Sign out", { scope.launch { AppState.stack.clear(); Auth.signOut(ctx) } }, Modifier.fillMaxWidth(), enabled = !busy)
            Muted("Tovvy can't move money.", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 14.dp))
        }
    }

    if (notice) TovvySheet(onDismiss = { notice = false }) {
        Text("Privacy notice", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(10.dp))
        Column(Modifier.verticalScroll(rememberScrollState()).heightIn(max = 520.dp)) { ConsentPoints() }
        Spacer(Modifier.height(12.dp))
        PrimaryButton("Close", { notice = false }, Modifier.fillMaxWidth())
    }

    if (picker) ThemePicker(AppState.themeMode, onDismiss = { picker = false }) {
        AppState.themeMode = it; prefs.themeMode = it; picker = false
    }

    when (confirm) {
        "withdraw" -> ConfirmDialog("Withdraw consent?", "Tovvy stops reading money alerts and drops anything not yet uploaded. " +
            "What's already stored stays until you delete your account.", confirm = "Withdraw", dismiss = "Cancel", destructive = true,
            onDismiss = { confirm = null }, onConfirm = {
                confirm = null; busy = true
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { Account.withdrawConsent(ctx) } }
                        .onSuccess { AppState.consented = false; AppState.stack.clear(); AppState.changed() }
                        .onFailure { snack.show(friendly(it)) }
                    busy = false
                }
            })
        "delete" -> ConfirmDialog("Delete your Tovvy account?", "This permanently deletes your Tovvy account and everything stored: " +
            "payments, splits and who owes whom. It can't be undone. Encrypted backups are erased within 31 days. Your Google account " +
            "is not affected. Your invite (just your email) stays so you can sign in again; ask us to remove it." + if (Auth.required) "\n\nYou'll confirm with Google first." else "",
            confirm = "Delete", dismiss = "Cancel", destructive = true, onDismiss = { confirm = null }, onConfirm = {
                confirm = null; busy = true; snack.show("Deleting…")
                scope.launch {
                    val activity = ctx as android.app.Activity
                    val before = Auth.uid
                    val reauth = if (Auth.required) Auth.signIn(activity) else Auth.Result.Ok
                    if (reauth != Auth.Result.Ok) {
                        snack.show((reauth as? Auth.Result.Failed)?.message ?: "Deletion cancelled.")
                        busy = false; return@launch
                    }
                    if (Auth.uid != before) {            // picked a different Google account: never delete that one
                        Auth.signOut(ctx)
                        snack.show("That was a different Google account. Nothing was deleted; please sign in again.")
                        busy = false; return@launch
                    }
                    runCatching { withContext(Dispatchers.IO) { Api(prefs).deleteAccount(); Account.wipeLocal(ctx) } }
                        .onSuccess { AppState.stack.clear(); Account.resetGates() }
                        .onFailure { snack.show(friendly(it)); busy = false }
                }
            })
    }
}

private fun themeLabel(mode: String) = when (mode) {
    ThemeMode.LIGHT -> "Light"
    ThemeMode.DARK -> "Dark"
    else -> "Use phone setting"
}

/** Appearance: phone setting (default), light or dark. Applies at once. */
@Composable
private fun ThemePicker(current: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Brand.Raised, shape = RoundedCornerShape(28.dp),
        title = { Text("Theme", style = MaterialTheme.typography.headlineMedium) },
        text = {
            Column(Modifier.selectableGroup()) {
                ThemeMode.all.forEach { mode ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .selectable(selected = mode == current, role = Role.RadioButton, onClick = { onPick(mode) }),
                        verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = mode == current, onClick = null,
                            colors = RadioButtonDefaults.colors(selectedColor = Brand.Ink, unselectedColor = Brand.Outline))
                        Spacer(Modifier.width(12.dp))
                        Text(themeLabel(mode), style = MaterialTheme.typography.titleMedium)
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Close", style = MaterialTheme.typography.labelLarge, color = Brand.Ink) } })
}
