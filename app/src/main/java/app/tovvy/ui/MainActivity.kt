package app.tovvy.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.People
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.tovvy.capture.Sms
import app.tovvy.data.Api
import app.tovvy.data.Auth
import app.tovvy.data.Beta
import app.tovvy.data.Prefs
import app.tovvy.push.Push
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.DarkBrand
import app.tovvy.ui.theme.LightBrand
import app.tovvy.ui.theme.LocalLightScreen
import app.tovvy.ui.theme.ThemeMode
import app.tovvy.ui.theme.TovvyTheme
import app.tovvy.ui.theme.isDarkTheme
import app.tovvy.work.Workers
import app.tovvy.work.sendHeartbeat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppState.load(this)
        val nightNow = (resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
            android.content.res.Configuration.UI_MODE_NIGHT_YES
        applyBars(when (AppState.themeMode) { ThemeMode.DARK -> true; ThemeMode.LIGHT -> false; else -> nightNow })
        if (intent?.getBooleanExtra(app.tovvy.places.Places.EXTRA_TAG, false) == true) AppState.tagFromTap = true
        val startTab = Tab.entries.firstOrNull { it.name == intent?.getStringExtra(Push.EXTRA_TAB) } ?: Tab.Home
        setContent {
            val dark = isDarkTheme(AppState.themeMode)
            var lightScreen by remember { mutableStateOf(false) }
            val barsDark = dark && !lightScreen
            // Bar icons follow the in-app choice (and full-screen brand moments), not just the phone's setting.
            DisposableEffect(barsDark) { applyBars(barsDark); onDispose {} }
            CompositionLocalProvider(LocalLightScreen provides { lightScreen = it }) { TovvyTheme(dark) {
                val prefs = remember { Prefs(this) }
                var signedIn by remember { mutableStateOf(!Auth.required || Auth.signedIn) }
                var welcomed by remember { mutableStateOf(prefs.welcomeSeen || signedIn) }
                if (Auth.required) DisposableEffect(Unit) { onDispose(Auth.observe { signedIn = it }) }
                // ADR-020 beta gate. Server is authoritative; a known-invited account (or a pre-allowlist install that
                // had consented) gets in straight away and is re-checked in the background.
                fun who() = if (Auth.required) Auth.uid else prefs.devUid
                fun trusted() = Beta.approved(prefs, who()) || Beta.legacy(prefs)
                var gate by remember { mutableStateOf<Gate>(if (trusted()) Gate.In else Gate.Checking) }
                var recheck by remember { mutableIntStateOf(0) }
                DisposableEffect(Unit) {
                    Beta.onNotInvited = { recheck++ }
                    onDispose { Beta.onNotInvited = null }
                }
                LaunchedEffect(signedIn, recheck) {
                    if (!signedIn) { gate = Gate.Checking; return@LaunchedEffect }
                    if (gate !is Gate.In || !trusted()) gate = Gate.Checking
                    runCatching { withContext(Dispatchers.IO) { Api(prefs).access() } }
                        .onSuccess { a -> Beta.remember(prefs, who(), a); gate = if (a.approved) Gate.In else Gate.Out(a) }
                        .onFailure { if (gate !is Gate.In) gate = Gate.Failed }
                }
                // Server is authoritative for consent (version bumps, withdrawal on another device).
                LaunchedEffect(signedIn, gate == Gate.In) {
                    if (!signedIn || gate != Gate.In) return@LaunchedEffect
                    runCatching { withContext(Dispatchers.IO) { Api(prefs).me() } }.onSuccess { me ->
                        prefs.consentedVersion = if (me.capture_allowed) me.capture_consent.version else null
                        AppState.consented = me.capture_allowed
                    }
                }
                val snackHost = remember { SnackbarHostState() }
                val scope = rememberCoroutineScope()
                val snacker = remember { Snacker(snackHost, scope) }
                CompositionLocalProvider(LocalSnack provides snacker) {
                    Box(Modifier.fillMaxSize().background(Brand.Bg)) {
                        when {
                            !signedIn && !welcomed -> Welcome { prefs.welcomeSeen = true; welcomed = true }
                            !signedIn -> SignIn()
                            gate == Gate.Checking -> AccessCheck(failed = false) {}
                            gate == Gate.Failed -> AccessCheck(failed = true) { recheck++ }
                            gate is Gate.Out && AppState.stack.lastOrNull() == Route.Account -> {
                                BackHandler { AppState.pop() }
                                AccountScreen()
                            }
                            gate is Gate.Out -> Waitlist((gate as Gate.Out).access, onMyData = { AppState.push(Route.Account) }) { a ->
                                Beta.remember(prefs, who(), a); gate = if (a.approved) Gate.In else Gate.Out(a)
                            }
                            AppState.restarting -> ConsentScreen(onCancel = { AppState.restarting = false })
                            // Withdrawn consent keeps Home readable in stopped mode (design 39); new users see the notice.
                            !AppState.consented && !AppState.onboarded -> ConsentScreen()
                            !AppState.onboarded -> Onboarding { prefs.onboarded = true; AppState.onboarded = true }
                            else -> Shell(startTab)
                        }
                    }
                }
            } }
        }
    }

    /** Edge-to-edge with bar icons and window background matching the in-app theme (no white flash on dark). */
    private fun applyBars(dark: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
            navigationBarStyle = SystemBarStyle.auto(LightNavScrim, DarkNavScrim) { dark },
        )
        window.setBackgroundDrawable(android.graphics.drawable.ColorDrawable((if (dark) DarkBrand else LightBrand).bg.toArgb()))
    }
}

// Same scrims enableEdgeToEdge() uses by default (only visible with 3-button navigation).
private val LightNavScrim = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DarkNavScrim = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

enum class Tab(val title: String) { Home("Home"), Activity("Activity"), People("People"), Attention("Inbox") }

@Composable
private fun Shell(startTab: Tab = Tab.Home) {
    val ctx = LocalContext.current
    var tab by rememberSaveable { mutableStateOf(startTab) }
    var inboxCount by remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            withContext(Dispatchers.IO) {
                if (AppState.consented) {
                    Sms.scanInbox(ctx)                       // catch anything missed while closed
                    Workers.uploadSoon(ctx)
                    runCatching { sendHeartbeat(ctx) }
                    // A-4: opened from the notification, or within 10 min of a payment -> one reading for those payments
                    val source = if (AppState.tagFromTap) "tap" else "app_open"
                    AppState.tagFromTap = false
                    runCatching { app.tovvy.places.Places.tagRecent(ctx, source) }
                }
                Push.syncToken(ctx)
            }
            AppState.changed()                               // fresh numbers every time the app comes back
        }
    }
    LaunchedEffect(AppState.dataVersion) {
        runCatching { withContext(Dispatchers.IO) { Api(Prefs(ctx)).inbox().items.size } }.onSuccess { inboxCount = it }
    }
    val top = AppState.stack.lastOrNull()
    BackHandler(enabled = top != null) { AppState.pop() }
    val snacker = LocalSnack.current

    Box(Modifier.fillMaxSize()) {
        Scaffold(containerColor = Brand.Bg, bottomBar = {
            Column {
                HorizontalDivider(color = Brand.Line)
                NavigationBar(containerColor = Brand.Bg, tonalElevation = 0.dp) {
                    Tab.entries.forEach { t ->
                        val selected = tab == t
                        NavigationBarItem(selected = selected, onClick = { tab = t },
                            label = { Text(t.title, style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)) },
                            colors = NavigationBarItemDefaults.colors(indicatorColor = Brand.Surface,
                                selectedIconColor = Brand.Ink, selectedTextColor = Brand.Ink,
                                unselectedIconColor = Brand.Ink2, unselectedTextColor = Brand.Ink2),
                            icon = {
                                val icon = when (t) {
                                    Tab.Home -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
                                    Tab.Activity -> if (selected) Icons.AutoMirrored.Rounded.ReceiptLong else Icons.AutoMirrored.Outlined.ReceiptLong
                                    Tab.People -> if (selected) Icons.Rounded.People else Icons.Outlined.People
                                    Tab.Attention -> if (selected) Icons.Rounded.Inbox else Icons.Outlined.Inbox
                                }
                                if (t == Tab.Attention && inboxCount > 0) BadgedBox(badge = {
                                    Badge(containerColor = Brand.GuavaDeep, contentColor = Brand.Bg) {
                                        Text(if (inboxCount > 9) "9+" else "$inboxCount", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold)
                                    }
                                }) { Icon(icon, null) } else Icon(icon, null)
                            })
                    }
                }
            }
        }, snackbarHost = { if (top == null) TovvySnackbarHost(snacker) }) { pad ->
            Box(Modifier.padding(bottom = pad.calculateBottomPadding()).fillMaxSize()) {
                when (tab) {
                    Tab.Home -> HomeScreen(goTab = { tab = it })
                    Tab.Activity -> ActivityScreen()
                    Tab.People -> PeopleScreen()
                    Tab.Attention -> AttentionScreen(inboxCount)
                }
            }
        }
        if (top != null) Box(Modifier.fillMaxSize().background(Brand.Bg)) {
            when (top) {
                Route.Account -> AccountScreen()
                Route.Ask -> AskScreen()
                is Route.Payment -> PaymentScreen(top.txn)
                is Route.CategorySpend -> CategorySpendScreen(top.category, top.month)
            }
            TovvySnackbarHost(snacker, Modifier.align(Alignment.BottomCenter).padding(bottom = 16.dp))
        }
    }
}
