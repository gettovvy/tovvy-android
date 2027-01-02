package app.tovvy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.CallReceived
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ConfirmationNumber
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Flight
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalAtm
import androidx.compose.material.icons.rounded.LocalGasStation
import androidx.compose.material.icons.rounded.LocalTaxi
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Receipt
import androidx.compose.material.icons.rounded.Restaurant
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.ShoppingBag
import androidx.compose.material.icons.rounded.ShoppingBasket
import androidx.compose.material.icons.rounded.Smartphone
import androidx.compose.material.icons.rounded.SyncAlt
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.tovvy.R
import app.tovvy.ui.theme.Baloo2
import app.tovvy.ui.theme.Brand
import app.tovvy.ui.theme.TovvyText
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ snackbar

/** App-wide snackbar: Jamun, Marigold action, optional brand mark for "Sorted" only. */
class Snacker(val host: SnackbarHostState, val scope: CoroutineScope) {
    var sorted = false
        private set

    fun show(message: String, action: String? = null, sorted: Boolean = false, onAction: () -> Unit = {}) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            this@Snacker.sorted = sorted
            val r = host.showSnackbar(message, actionLabel = action,
                duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) onAction()
        }
    }
}

val LocalSnack = staticCompositionLocalOf<Snacker> { error("no snacker") }

/** "X paid you back ₹Y. Sorted." with Undo when the server gave a settlement id. */
fun Snacker.sorted(message: String, settlementId: String?, api: app.tovvy.data.Api) {
    if (settlementId == null) { show(message, sorted = true); return }
    show(message, action = "Undo", sorted = true) {
        scope.launch {
            runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { api.undoSettlement(settlementId) } }
                .onSuccess { show("Undone. It's open again."); AppState.changed() }
                .onFailure { show(friendly(it)) }
        }
    }
}

@Composable
fun TovvySnackbarHost(snacker: Snacker, modifier: Modifier = Modifier) {
    androidx.compose.material3.SnackbarHost(snacker.host, modifier) { data ->
        Snackbar(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), shape = RoundedCornerShape(16.dp),
            containerColor = Brand.Hero, contentColor = Brand.OnHero, actionContentColor = Brand.Marigold,
            action = data.visuals.actionLabel?.let { a ->
                { TextButton(onClick = { data.performAction() }) { Text(a, color = Brand.Marigold, fontWeight = FontWeight.ExtraBold) } }
            }) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (snacker.sorted) Image(painterResource(R.drawable.tovvy_mark), null, Modifier.size(26.dp))
                Text(data.visuals.message, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

// ------------------------------------------------------------------ buttons

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                  busy: String? = null, small: Boolean = false) {
    Button(onClick = onClick, enabled = enabled && busy == null, modifier = modifier.heightIn(min = if (small) 44.dp else 52.dp),
        shape = CircleShape, contentPadding = PaddingValues(horizontal = if (small) 18.dp else 24.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Brand.Primary, contentColor = Brand.OnPrimary,
            disabledContainerColor = Brand.DisabledBg, disabledContentColor = Brand.Outline)) {
        if (busy != null) {
            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = LocalContentColor.current)
            Spacer(Modifier.width(8.dp))
        }
        Text(busy ?: text, style = if (small) MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp) else MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true,
                    small: Boolean = false, icon: ImageVector? = null) {
    OutlinedButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = if (small) 44.dp else 52.dp),
        shape = CircleShape, border = BorderStroke(1.5.dp, if (enabled) Brand.Ink else Brand.Outline),
        contentPadding = PaddingValues(horizontal = if (small) 18.dp else 24.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = Brand.Ink)) {
        icon?.let { Icon(it, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)) }
        Text(text, style = if (small) MaterialTheme.typography.labelLarge.copy(fontSize = 15.sp) else MaterialTheme.typography.labelLarge)
    }
}

/** Underlined text action for flows (Not now, Skip for now). */
@Composable
fun LinkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Brand.Ink,
               underline: Boolean = true, enabled: Boolean = true) {
    TextButton(onClick = onClick, enabled = enabled, modifier = modifier.heightIn(min = 48.dp)) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = color,
            textDecoration = if (underline) TextDecoration.Underline else null)
    }
}

// ------------------------------------------------------------------ surfaces

@Composable
fun TovvyCard(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: PaddingValues = PaddingValues(16.dp),
              content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(Brand.Bg)
        .border(1.dp, Brand.Line, MaterialTheme.shapes.large)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }.padding(padding), content = content)
}

@Composable
fun SoftCard(modifier: Modifier = Modifier, color: Color = Brand.Surface, padding: PaddingValues = PaddingValues(16.dp),
             radius: Dp = 24.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(radius)).background(color).padding(padding), content = content)
}

@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, top: Dp = 26.dp, action: String? = null, onAction: () -> Unit = {}) {
    Row(modifier.fillMaxWidth().padding(top = top, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraBold),
            modifier = Modifier.weight(1f).semantics { heading() })
        action?.let {
            Text(it, style = MaterialTheme.typography.titleSmall, color = Brand.GuavaDeep,
                modifier = Modifier.clip(CircleShape).clickable(onClick = onAction).padding(8.dp))
        }
    }
}

@Composable
fun Eyebrow(text: String, color: Color = Brand.GuavaDeep) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = color)
}

@Composable
fun Muted(text: String, modifier: Modifier = Modifier, style: TextStyle = MaterialTheme.typography.bodyMedium,
          textAlign: TextAlign? = null) {
    Text(text, modifier, style = style, color = Brand.Ink2, textAlign = textAlign)
}

@Composable
fun Divider() = HorizontalDivider(color = Brand.Line, thickness = 1.dp)

// ------------------------------------------------------------------ bars

@Composable
fun TopBar(title: String, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().statusBarsPadding().height(64.dp).padding(start = if (onBack != null) 4.dp else 20.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        onBack?.let {
            IconButton(onClick = it, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
        }
        Text(title, style = if (onBack != null) MaterialTheme.typography.headlineSmall else TovvyText.AppBarTitle,
            modifier = Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis)
        actions()
    }
}

@Composable
fun Wordmark(height: Dp = 26.dp) {
    // Follows the in-app theme (not the phone's night config), so pick the drawable here rather than via values-night.
    Image(painterResource(if (Brand.isDark) R.drawable.tovvy_wordmark_dark else R.drawable.tovvy_wordmark), contentDescription = "Tovvy", modifier = Modifier.height(height))
}

// ------------------------------------------------------------------ pills, tiles, avatars

enum class PillStyle { Soft, Outline, Selected, Sorted }

@Composable
fun Pill(text: String, style: PillStyle = PillStyle.Soft, small: Boolean = false, icon: ImageVector? = null,
         onClick: (() -> Unit)? = null) {
    val (bg, fg) = when (style) {
        PillStyle.Soft -> Brand.Surface to Brand.Ink
        PillStyle.Outline -> Brand.Bg to Brand.Ink
        PillStyle.Selected -> Brand.Primary to Brand.OnPrimary
        PillStyle.Sorted -> Brand.Bg to Brand.Settled
    }
    val border = when (style) { PillStyle.Outline -> Brand.Ink; PillStyle.Sorted -> Brand.Settled; else -> null }
    val shape = CircleShape
    Row(Modifier.let { if (onClick != null) it.heightIn(min = 48.dp) else it }, verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.clip(shape).background(bg).let { m -> border?.let { m.border(1.5.dp, it, shape) } ?: m }
            .let { if (onClick != null) it.clickable(role = Role.Button, onClick = onClick) else it }
            .height(if (small) 22.dp else 32.dp).padding(horizontal = if (small) 8.dp else 12.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 4.dp else 6.dp)) {
            icon?.let { Icon(it, null, Modifier.size(if (small) 12.dp else 16.dp), tint = fg) }
            Text(text, color = fg, maxLines = 1, style = MaterialTheme.typography.labelMedium.copy(fontSize = if (small) 11.5.sp else 13.sp))
        }
    }
}

@Composable
fun SortedPill() = Pill("Sorted", PillStyle.Sorted, small = true, icon = Icons.Rounded.Check)

fun categoryIcon(category: String): ImageVector = when (category) {
    "food_delivery" -> Icons.Rounded.Inventory2
    "food_dining" -> Icons.Rounded.Restaurant
    "groceries" -> Icons.Rounded.ShoppingBasket
    "cabs" -> Icons.Rounded.LocalTaxi
    "transport" -> Icons.Rounded.DirectionsBus
    "shopping" -> Icons.Rounded.ShoppingBag
    "bills_utilities" -> Icons.Rounded.Bolt
    "telecom" -> Icons.Rounded.Smartphone
    "subscriptions" -> Icons.Rounded.Autorenew
    "rent_housing" -> Icons.Rounded.Home
    "lodging" -> Icons.Rounded.Hotel
    "health" -> Icons.Rounded.Favorite
    "entertainment" -> Icons.Rounded.ConfirmationNumber
    "travel" -> Icons.Rounded.Flight
    "fuel" -> Icons.Rounded.LocalGasStation
    "education" -> Icons.Rounded.School
    "transfer_person" -> Icons.Rounded.Person
    "transfer_self" -> Icons.Rounded.SyncAlt
    "income_salary" -> Icons.Rounded.Work
    "insurance" -> Icons.Rounded.Security
    "investments" -> Icons.Rounded.TrendingUp
    "cash_withdrawal" -> Icons.Rounded.LocalAtm
    "fees_charges" -> Icons.Rounded.Receipt
    "received" -> Icons.AutoMirrored.Rounded.CallReceived
    else -> Icons.Rounded.MoreHoriz
}

@Composable
fun CategoryTile(category: String, size: Dp = 44.dp, dark: Boolean = false) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 14 / 44)).background(if (dark) Brand.Hero else Brand.Surface),
        contentAlignment = Alignment.Center) {
        Icon(categoryIcon(category), null, Modifier.size(size / 2), tint = if (dark) Brand.OnHero else Brand.Ink)
    }
}

@Composable
fun IconTile(icon: ImageVector, size: Dp = 44.dp, bg: Color = Brand.Surface, tint: Color = Brand.Ink) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 14 / 44)).background(bg), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size / 2), tint = tint)
    }
}

@Composable
fun Avatar(name: String, size: Dp = 44.dp, bg: Color = Brand.Surface) {
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(name.trim().firstOrNull()?.uppercase() ?: "?", fontFamily = Baloo2, fontWeight = FontWeight.ExtraBold,
            fontSize = (size.value * 0.42f).sp, color = Brand.Ink)
    }
}

// ------------------------------------------------------------------ rows

/** One line of money (design-system §8.3). [subline] sits under the amount ("Your share ₹400"). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PaymentRow(title: String, subtitle: String, amount: String, category: String, modifier: Modifier = Modifier,
               subline: String? = null, tags: List<String> = emptyList(), place: String? = null, struck: Boolean = false,
               a11y: String? = null, onClick: (() -> Unit)? = null) {
    Row(modifier.fillMaxWidth().heightIn(min = 64.dp)
        .let { if (onClick != null) it.clickable(onClick = onClick) else it }
        .semantics(mergeDescendants = true) { a11y?.let { contentDescription = it } }
        .padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        CategoryTile(category)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = Brand.Ink2, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (tags.isNotEmpty() || place != null) FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                place?.let { Pill(it, small = true, icon = Icons.Rounded.LocationOn) }
                tags.forEach { Pill(it, small = true) }
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(horizontalAlignment = Alignment.End) {
            Text(amount, style = TovvyText.RowAmount, color = if (struck) Brand.Ink.copy(alpha = .6f) else Brand.Ink,
                textDecoration = if (struck) TextDecoration.LineThrough else null)
            subline?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Brand.Ink2) }
        }
    }
}

@Composable
fun DayHeader(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = Brand.Ink2, modifier = Modifier.padding(top = 18.dp, bottom = 2.dp))
}

// ------------------------------------------------------------------ banners and notes

/** Strong banner for something that stops capture (design-system §8.9). Always first on Home. */
@Composable
fun ProblemBanner(title: String, body: String?, button: String?, onButton: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Surface)
        .border(2.dp, Brand.Ink, RoundedCornerShape(20.dp)).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(Icons.Rounded.WarningAmber, null, Modifier.size(24.dp), tint = Brand.GuavaDeep)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            body?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
            button?.let { Spacer(Modifier.height(8.dp)); PrimaryButton(it, onButton, small = true) }
        }
    }
}

/** Calm note: information, not an error. */
@Composable
fun CalmNote(title: String, body: String? = null, modifier: Modifier = Modifier, icon: ImageVector = Icons.Rounded.Info,
             content: @Composable ColumnScope.() -> Unit = {}) {
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Brand.Surface2).padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Icon(icon, null, Modifier.size(22.dp), tint = Brand.Ink)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            body?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = Brand.Ink2) }
            content()
        }
    }
}

/** UPI-alert style card showing a stored (already redacted) alert exactly as kept (design-system §8.4). */
@Composable
fun AlertPing(source: String, body: String, sms: Boolean, modifier: Modifier = Modifier, compact: Boolean = false,
              shadow: Boolean = true, icon: ImageVector? = null, trailing: @Composable (() -> Unit)? = null) {
    val shape = RoundedCornerShape(if (compact) 14.dp else 18.dp)
    Box(modifier.fillMaxWidth()) {
        if (shadow) Box(Modifier.matchParentSize().offset(3.dp, 4.dp).clip(shape).background(Brand.Ink))
        Row(Modifier.fillMaxWidth().clip(shape).background(Brand.Bg).border(2.dp, Brand.Ink, shape)
            .padding(horizontal = if (compact) 10.dp else 12.dp, vertical = if (compact) 8.dp else 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(if (compact) 28.dp else 34.dp).clip(RoundedCornerShape(10.dp))
                .background(if (sms) Brand.Guava else Brand.Marigold).border(1.5.dp, Brand.OnAccent, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center) {
                Icon(icon ?: Icons.Rounded.AccountBalance, null, Modifier.size(if (compact) 16.dp else 20.dp), tint = Brand.OnAccent)
            }
            Column(Modifier.weight(1f)) {
                Text(source, style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp), color = Brand.Ink2)
                Text(body, style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold,
                    fontSize = if (compact) 12.5.sp else 13.sp, lineHeight = if (compact) 16.sp else 18.sp))
            }
            trailing?.invoke()
        }
    }
}

// ------------------------------------------------------------------ progress, empty, skeleton

@Composable
fun StepProgress(step: Int, total: Int) {
    Column {
        Row(Modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(total) { i ->
                Box(Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp))
                    .background(if (i < step) Brand.Ink else Brand.Line))
            }
        }
        Text("Step $step of $total", style = MaterialTheme.typography.labelMedium, color = Brand.Ink2,
            modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable
fun EmptyState(title: String, body: String, modifier: Modifier = Modifier, action: String? = null, onAction: () -> Unit = {}) {
    SoftCard(modifier.padding(top = 8.dp), color = Brand.Surface2, padding = PaddingValues(horizontal = 20.dp, vertical = 24.dp), radius = 28.dp) {
        Text(title, style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(6.dp))
        Text(body, style = TovvyText.Body15, color = Brand.Ink2)
        action?.let { Spacer(Modifier.height(16.dp)); SecondaryButton(it, onAction, small = true) }
    }
}

@Composable
fun SkeletonBlock(height: Dp, modifier: Modifier = Modifier, radius: Dp = 24.dp) {
    Box(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(radius)).background(Brand.Skeleton))
}

// ------------------------------------------------------------------ sheets and dialogs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TovvySheet(onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = Brand.Raised,
        scrimColor = Brand.Scrim.copy(alpha = .45f), shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 16.dp).navigationBarsPadding(), content = content)
    }
}

@Composable
fun ConfirmDialog(title: String, body: String, confirm: String, dismiss: String, destructive: Boolean,
                  onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(onDismissRequest = onDismiss, containerColor = Brand.Raised, shape = RoundedCornerShape(28.dp),
        title = { Text(title, style = MaterialTheme.typography.headlineMedium) },
        text = { Text(body, style = TovvyText.Body15, color = Brand.Ink2) },
        confirmButton = { TextButton(onClick = onConfirm) {
            Text(confirm, style = MaterialTheme.typography.labelLarge, color = if (destructive) Brand.GuavaDeep else Brand.Ink)
        } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(dismiss, style = MaterialTheme.typography.labelLarge, color = Brand.Ink) } })
}

@Composable
fun TovvyField(value: String, onChange: (String) -> Unit, placeholder: String, modifier: Modifier = Modifier,
               singleLine: Boolean = true, keyboardOptions: androidx.compose.foundation.text.KeyboardOptions =
                   androidx.compose.foundation.text.KeyboardOptions.Default,
               keyboardActions: androidx.compose.foundation.text.KeyboardActions =
                   androidx.compose.foundation.text.KeyboardActions.Default, trailing: @Composable (() -> Unit)? = null) {
    OutlinedTextField(value, onChange, modifier.fillMaxWidth(), singleLine = singleLine, shape = RoundedCornerShape(16.dp),
        placeholder = { Text(placeholder, color = Brand.Ink2) }, textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, trailingIcon = trailing,
        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Brand.Ink, unfocusedBorderColor = Brand.Outline,
            cursorColor = Brand.GuavaDeep))
}

/** Text with every ₹ amount in [accent] (tip titles on Jamun). The text itself is never changed. */
fun highlightAmounts(text: String, accent: Color): androidx.compose.ui.text.AnnotatedString =
    androidx.compose.ui.text.buildAnnotatedString {
        var last = 0
        Regex("₹[\\d,]+(\\.\\d+)?").findAll(text).forEach { m ->
            append(text.substring(last, m.range.first))
            pushStyle(androidx.compose.ui.text.SpanStyle(color = accent)); append(m.value); pop()
            last = m.range.last + 1
        }
        append(text.substring(last))
    }

/** "₹1,200" -> "1,200 rupees" for TalkBack. */
fun spoken(amount: String): String = amount.replace("+₹", "plus ").replace("₹", "") + " rupees"

