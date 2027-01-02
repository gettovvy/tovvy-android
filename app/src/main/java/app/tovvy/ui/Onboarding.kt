package app.tovvy.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.tovvy.BuildConfig
import app.tovvy.R
import app.tovvy.data.Account
import app.tovvy.data.Api
import app.tovvy.data.Auth
import app.tovvy.data.Prefs
import app.tovvy.push.Push
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.BrandMoment
import app.tovvy.ui.theme.TovvyText
import app.tovvy.work.Workers
import app.tovvy.work.captureState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** A full-height flow page: scrolling content, buttons pinned at the bottom. */
@Composable
fun FlowPage(bg: Color = Brand.Bg, buttons: @Composable ColumnScope.() -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxSize().background(bg).statusBarsPadding().navigationBarsPadding()) {
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Spacer(Modifier.height(16.dp))
            content()
            Spacer(Modifier.height(16.dp))
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), horizontalAlignment = Alignment.CenterHorizontally, content = buttons)
    }
}

@Composable
private fun IconLine(icon: ImageVector, text: String, muted: Boolean = false) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = Brand.GuavaDeep)
        Text(text, style = MaterialTheme.typography.bodyMedium, color = if (muted) Brand.Ink2 else Brand.Ink, modifier = Modifier.weight(1f))
    }
}

// ------------------------------------------------------------------ 01 Welcome

@Composable
fun Welcome(onStart: () -> Unit) = BrandMoment(fullScreen = true) {
    FlowPage(bg = Brand.Surface, buttons = { PrimaryButton("Get started", onStart, Modifier.fillMaxWidth()) }) {
        Spacer(Modifier.height(8.dp))
        Wordmark(30.dp)
        Spacer(Modifier.height(36.dp))
        Text("Know what your money is up to.", style = MaterialTheme.typography.displayMedium.copy(fontSize = 40.sp, lineHeight = 44.sp))
        Spacer(Modifier.height(14.dp))
        Text("Tovvy reads the money alerts on your phone and turns them into small tips from your own spending. " +
            "It also remembers who owes you.", style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp))
        Spacer(Modifier.height(26.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(Brand.Hero).padding(20.dp)) {
            Eyebrow("Example tip", Brand.Marigold)
            Spacer(Modifier.height(8.dp))
            Text(highlightAmounts("4 late-night food orders. ₹1,640.", Brand.Marigold), style = TovvyText.TipTitle, color = Brand.OnHero)
            Spacer(Modifier.height(14.dp))
            TryChip("Try", "Cook 2 of them. Keep about ₹600.", onClick = null)
        }
        Spacer(Modifier.height(22.dp))
        Text("Tovvy can't move money, never messages anyone for you, and isn't a bank.",
            style = MaterialTheme.typography.bodyMedium, color = Brand.Ink2)
    }
}

// ------------------------------------------------------------------ 02 Sign in

/** A-1: one Google account per user; the server derives the tenant from the verified Firebase token. */
@Composable
fun SignIn() {
    val ctx = LocalContext.current
    val activity = ctx as Activity
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    FlowPage(buttons = {
        error?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp)) }
        PrimaryButton("Continue with Google", busy = if (busy) "Signing in…" else null, modifier = Modifier.fillMaxWidth(), onClick = {
            busy = true; error = null
            scope.launch {
                when (val r = Auth.signIn(activity)) {
                    Auth.Result.Ok -> { Workers.uploadSoon(ctx); Push.syncToken(ctx) }
                    Auth.Result.Cancelled -> {}
                    is Auth.Result.Failed -> error = "Couldn't sign you in. Check your connection and try again."
                }
                busy = false
            }
        })
        Text("Tovvy can't move money.", style = MaterialTheme.typography.bodySmall, color = Brand.Ink2, modifier = Modifier.padding(top = 8.dp))
    }) {
        BrandMoment {
            SoftCard(padding = PaddingValues(vertical = 36.dp), radius = 32.dp) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Image(painterResource(R.drawable.tovvy_icon), null, Modifier.size(72.dp))
                    Spacer(Modifier.height(14.dp))
                    Wordmark(28.dp)
                }
            }
        }
        Spacer(Modifier.height(28.dp))
        Text("Money, sorted.", style = MaterialTheme.typography.displayMedium)
        Spacer(Modifier.height(10.dp))
        Text("Sign in with Google so your payments and who-owes-whom stay yours.", style = MaterialTheme.typography.bodyLarge)
        Spacer(Modifier.height(18.dp))
        listOf("Only to sign you in", "Never your Gmail, contacts or Drive", "Delete your account any time").forEach {
            Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(24.dp).clip(RoundedCornerShape(12.dp)).background(Brand.Primary), contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = Brand.OnPrimary)
                }
                Text(it, style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

// ------------------------------------------------------------------ 03 Consent

/** Notice v2026-12-28: GTM wording, facts verified by EPD; point 1 fixed per QA (no "never uploaded"). */
val CONSENT_POINTS = listOf(
    Triple(Icons.Rounded.ChatBubbleOutline, "What Tovvy reads.", "Money alerts from your bank's SMS and your payment apps. " +
        "OTPs and personal messages are filtered out on your phone."),
    Triple(Icons.Rounded.VisibilityOff, "What gets scrambled first.", "Account numbers, UPI IDs and reference numbers become " +
        "codes on your phone. Phone numbers, emails and links are removed."),
    Triple(Icons.Rounded.Storage, "Where it's kept.", "On Tovvy's server in Mumbai, India, with an encrypted backup every day."),
    Triple(Icons.Rounded.AutoAwesome, "Who helps read it.", "An AI service (OpenAI) reads the scrambled text to work out each " +
        "payment. It doesn't use it to train its models."),
    Triple(Icons.Rounded.Shield, "What you can do, any time.", "Pause, download everything, or delete your account and data " +
        "from Home → Account. Deleted data leaves our backups within about a month. Your Google account is never touched."),
)

@Composable
fun ConsentPoints() {
    CONSENT_POINTS.forEach { (icon, title, body) ->
        Divider()
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            IconTile(icon, size = 40.dp)
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp))
                Text(body, style = MaterialTheme.typography.bodyMedium, color = Brand.Ink2, modifier = Modifier.padding(top = 2.dp))
            }
        }
    }
}

/** P-01: plain-language notice; capture uploads are refused by the server until this is accepted. */
@Composable
fun ConsentScreen(onCancel: (() -> Unit)? = null) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var version by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    LaunchedEffect(tick) {
        error = null
        runCatching { withContext(Dispatchers.IO) { Api(Prefs(ctx)).me() } }
            .onSuccess { version = it.consent_version_required }.onFailure { error = friendly(it) }
    }
    FlowPage(buttons = {
        error?.let {
            Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium)
            if (version == null) LinkButton("Try again", { tick++ })
        }
        PrimaryButton("Start Tovvy", enabled = version != null, busy = if (busy) "Starting…" else null,
            modifier = Modifier.fillMaxWidth(), onClick = {
                busy = true; error = null
                scope.launch {
                    runCatching { withContext(Dispatchers.IO) { Account.grantConsent(ctx, version!!) } }
                        .onSuccess { AppState.consented = true; AppState.restarting = false; Workers.uploadSoon(ctx) }
                        .onFailure { error = friendly(it) }
                    busy = false
                }
            })
        // Not now: nothing is captured or uploaded
        LinkButton("Not now", { if (onCancel != null) onCancel() else (ctx as? Activity)?.finish() }, enabled = !busy)
    }) {
        Text("Before Tovvy starts", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(6.dp))
        Muted("Plain words. Five things to know.")
        Spacer(Modifier.height(12.dp))
        ConsentPoints()
        version?.let { Muted("Privacy notice version $it", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 6.dp)) }
    }
}

// ------------------------------------------------------------------ 04–10 permissions

private enum class Step { Notifications, Sms, Push, Battery, Location, Done }

private val BATTERY_OEMS = listOf("xiaomi", "redmi", "poco", "realme", "oppo", "vivo", "iqoo", "oneplus", "samsung")

private fun batteryStepNeeded(ctx: Context): Boolean {
    val maker = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
    if (BATTERY_OEMS.none { it in maker }) return false
    val pm = ctx.getSystemService(Context.POWER_SERVICE) as PowerManager
    return !pm.isIgnoringBatteryOptimizations(ctx.packageName)
}

fun openAppSettings(ctx: Context) = runCatching {
    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
}

fun openNotificationAccess(ctx: Context) = runCatching { ctx.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }

/** Explain first, then ask for each permission separately with its purpose (brief §6). */
@Composable
fun Onboarding(done: () -> Unit) {
    val ctx = LocalContext.current
    val steps = remember {
        buildList {
            add(Step.Notifications)
            if (BuildConfig.SMS_CAPTURE) add(Step.Sms)
            if (Build.VERSION.SDK_INT >= 33) add(Step.Push)
            if (batteryStepNeeded(ctx)) add(Step.Battery)
            add(Step.Location); add(Step.Done)
        }
    }
    val counted = steps.count { it != Step.Location && it != Step.Done }
    var i by remember { mutableIntStateOf(0) }
    var refresh by remember { mutableIntStateOf(0) }
    val (listener, sms, _) = remember(refresh, i) { captureState(ctx) }
    val next = { i = (i + 1).coerceAtMost(steps.lastIndex) }
    val smsLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++; next() }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { next() }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(Unit) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { refresh++ } }
    var skipAsk by remember { mutableStateOf(false) }
    val n = i + 1

    when (steps[i]) {
        Step.Notifications -> FlowPage(buttons = {
            if (listener) PrimaryButton("Continue", next, Modifier.fillMaxWidth())
            else {
                PrimaryButton("Open notification access", { openNotificationAccess(ctx) }, Modifier.fillMaxWidth())
                LinkButton("Skip for now", { skipAsk = true })
            }
        }) {
            StepProgress(n, counted)
            Spacer(Modifier.height(14.dp))
            Text("Let Tovvy see your money alerts", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(10.dp))
            Text("Android's notification access covers all notifications. Tovvy looks for money alerts from banks and payment apps.",
                style = MaterialTheme.typography.bodyLarge)
            Spacer(Modifier.height(16.dp))
            FilterVisual()
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Surface).padding(14.dp, 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Lock, null, Modifier.size(22.dp), tint = Brand.GuavaDeep)
                Text("Tovvy can't make payments, so it has no use for your OTPs.", style = MaterialTheme.typography.titleSmall)
            }
            Spacer(Modifier.height(10.dp))
            Muted("You can turn this off any time in Android settings.", style = MaterialTheme.typography.bodySmall)
            if (listener) {
                Spacer(Modifier.height(12.dp))
                DoneRow("Notification access is on")
            }
        }
        Step.Sms -> FlowPage(buttons = {
            if (sms == true) PrimaryButton("Continue", next, Modifier.fillMaxWidth())
            else {
                PrimaryButton("Allow SMS", { smsLauncher.launch(arrayOf(Manifest.permission.RECEIVE_SMS, Manifest.permission.READ_SMS)) },
                    Modifier.fillMaxWidth())
                LinkButton("Skip for now", next)
            }
        }) {
            StepProgress(n, counted)
            Spacer(Modifier.height(14.dp))
            Text("Bank SMS", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(10.dp))
            Text("Many banks only send payments by SMS. Tovvy reads SMS from bank and payment senders, and filters out OTPs " +
                "and personal messages on your phone.", style = TovvyText.Body15)
            Spacer(Modifier.height(18.dp))
            SoftCard(padding = PaddingValues(16.dp, 20.dp)) {
                Text("Rs.240.00 debited from A/c XX•• via UPI to SHARMA TEA STALL. Not you? Call your bank.",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.clip(RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp)).background(Brand.Bg).padding(14.dp, 12.dp))
                Text("Bank SMS · example", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(start = 6.dp, top = 8.dp))
            }
            Spacer(Modifier.height(16.dp))
            IconLine(Icons.Rounded.History, "It starts from the last 3 days. It doesn't go through your older messages.")
            IconLine(Icons.Rounded.Info, "Skip it and you can still use Tovvy with app notifications. Some bank-only payments may not show.", muted = true)
            if (sms == true) { Spacer(Modifier.height(8.dp)); DoneRow("SMS allowed") }
        }
        Step.Push -> FlowPage(buttons = {
            PrimaryButton("Allow notifications", { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }, Modifier.fillMaxWidth())
            LinkButton("Not now", next)
        }) {
            StepProgress(n, counted)
            Spacer(Modifier.height(14.dp))
            Text("Quiet by default", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(10.dp))
            Text("Tovvy notifies you when something needs a decision, like a possible shared bill, and when there's a new tip. " +
                "Details stay hidden on the lock screen.", style = TovvyText.Body15)
            Spacer(Modifier.height(22.dp))
            SoftCard(padding = PaddingValues(16.dp, 24.dp), radius = 28.dp) {
                Muted("Your lock screen", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(bottom = 14.dp))
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Bg).padding(14.dp, 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(painterResource(R.drawable.tovvy_icon), null, Modifier.size(36.dp))
                    Column {
                        Muted("Tovvy · now", style = MaterialTheme.typography.labelSmall)
                        Text("Something needs your attention", style = MaterialTheme.typography.titleSmall)
                    }
                }
                Muted("No amounts or names on the lock screen.", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 12.dp))
            }
        }
        Step.Battery -> FlowPage(buttons = {
            PrimaryButton("Open battery settings", { openAppSettings(ctx) }, Modifier.fillMaxWidth())
            LinkButton("I've done this", next)
        }) {
            StepProgress(n, counted)
            Spacer(Modifier.height(14.dp))
            Text("Keep Tovvy running", style = MaterialTheme.typography.headlineLarge)
            Spacer(Modifier.height(10.dp))
            Text("Your phone may pause Tovvy to save battery. Then app alerts can be missed. Bank SMS are picked up next " +
                "time you open Tovvy.", style = TovvyText.Body15)
            Spacer(Modifier.height(18.dp))
            SoftCard {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconTile(Icons.Rounded.BatteryChargingFull, bg = Brand.Bg)
                    Text("Open battery settings and set Tovvy to Unrestricted or No restrictions.",
                        style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                }
            }
        }
        Step.Location -> LocationStep(next)
        Step.Done -> BrandMoment(fullScreen = true) { FlowPage(bg = Brand.Surface, buttons = { PrimaryButton("Go to Home", done, Modifier.fillMaxWidth()) }) {
            Spacer(Modifier.height(40.dp))
            Image(painterResource(R.drawable.tovvy_icon), null, Modifier.size(88.dp))
            Spacer(Modifier.height(32.dp))
            Text("You're set.", style = MaterialTheme.typography.displayLarge)
            Spacer(Modifier.height(12.dp))
            Text("Spend like you always do. Your payments show up in Activity as they come in, and splits work from day 1. " +
                "Tips appear once there's enough to say, usually week 2 or later.",
                style = MaterialTheme.typography.bodyLarge.copy(fontSize = 17.sp, lineHeight = 25.sp))
        } }
    }

    if (skipAsk) ConfirmDialog("Continue without it?",
        "Without notification access, Tovvy can't see payments from your payment apps." +
            (if (BuildConfig.SMS_CAPTURE) " Bank SMS still works if you allow it next," else "") +
            " and you can turn it on later from the Capture health warning on Home.",
        confirm = "Turn it on", dismiss = "Continue without it", destructive = false,
        onConfirm = { skipAsk = false; openNotificationAccess(ctx) }, onDismiss = { skipAsk = false; next() })
}

@Composable
private fun DoneRow(text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(24.dp).clip(RoundedCornerShape(12.dp)).background(Brand.Primary), contentAlignment = Alignment.Center) {
            Icon(Icons.Rounded.Check, null, Modifier.size(16.dp), tint = Brand.OnPrimary)
        }
        Text(text, style = MaterialTheme.typography.titleSmall)
    }
}

/** 04: a bank alert passes; an OTP and a chat stop on the phone. All made up. */
@Composable
private fun FilterVisual() {
    SoftCard(padding = PaddingValues(12.dp, 14.dp)) {
        AlertPing("Bank alert · now", "₹410 paid to Nomnom Foods", sms = true, compact = true, shadow = false) {
            Pill("Kept", PillStyle.Outline, small = true, icon = Icons.Rounded.Check)
        }
        Spacer(Modifier.height(8.dp))
        AlertPing("Messages · 2 min", "Your OTP is •••••• for login", sms = false, compact = true, shadow = false,
            icon = Icons.Rounded.Lock, modifier = Modifier.alpha(.5f)) { Pill("Filtered", PillStyle.Outline, small = true) }
        Spacer(Modifier.height(8.dp))
        AlertPing("Chat · 5 min", "Dinner at 9? Bring the cards", sms = false, compact = true, shadow = false,
            icon = Icons.Rounded.ChatBubbleOutline,
            modifier = Modifier.alpha(.5f)) { Pill("Filtered", PillStyle.Outline, small = true) }
        Text("Filtered out on your phone", style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp))
    }
}

/** 09 (optional, no step count). */
@Composable
private fun LocationStep(next: () -> Unit) {
    val ctx = LocalContext.current
    val c = rememberLocationController()
    val (askFg, _) = locationLaunchers(c)
    LaunchedEffect(c.on) { if (c.on) next() }
    FlowPage(buttons = {
        c.error?.let { Text(it, color = Brand.GuavaDeep, style = MaterialTheme.typography.bodyMedium) }
        PrimaryButton("Turn on", askFg, Modifier.fillMaxWidth())
        LinkButton("Not now", { Prefs(ctx).locationAsked = true; next() })
    }) {
        Pill("Optional")
        Spacer(Modifier.height(12.dp))
        Text("Save where you pay?", style = MaterialTheme.typography.headlineLarge)
        Spacer(Modifier.height(10.dp))
        Text(LOCATION_WHY, style = TovvyText.Body15)
        Spacer(Modifier.height(18.dp))
        SoftCard(padding = PaddingValues(20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                IconTile(Icons.Rounded.LocationOn, size = 52.dp, bg = Brand.Hero, tint = Brand.Marigold)
                Column {
                    Text("Chai ki tapri", style = MaterialTheme.typography.headlineSmall)
                    Muted("You named it", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        IconLine(Icons.Rounded.LocationOn, "Once per payment, when you tap Tovvy's notification or open the app soon after. Not in between.")
        IconLine(Icons.Rounded.Delete, "Turn it off any time in Account.")
    }
}

