package app.tovvy.ui

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.tovvy.data.Prefs

/** App-wide gates that screens deep in the tree can change (withdraw consent, delete account). */
object AppState {
    var consented by mutableStateOf(false)
    var onboarded by mutableStateOf(false)
    /** Prefs.themeMode held in state so an Appearance change applies at once. */
    var themeMode by mutableStateOf("system")
    /** Bumped after any change to payments, splits or people; screens reload on it. */
    var dataVersion by mutableIntStateOf(0)
    fun changed() { dataVersion++ }
    /** Pushed screens over the tabs (payment detail, account, ask). Back pops. */
    val stack = mutableStateListOf<Route>()
    fun push(r: Route) { stack.add(r) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    /** Stopped user tapped "Start again": show the consent screen over Home. */
    var restarting by mutableStateOf(false)
    /** Set when the app was opened from the "save where you are" notification (A-4). */
    @Volatile var tagFromTap = false

    fun load(ctx: Context) {
        val p = Prefs(ctx)
        consented = p.consentedVersion != null
        onboarded = p.onboarded
        themeMode = p.themeMode
    }
}

sealed interface Route {
    data object Account : Route
    data object Ask : Route
    data class Payment(val txn: app.tovvy.data.Txn) : Route
    data class CategorySpend(val category: String, val month: String) : Route
}
