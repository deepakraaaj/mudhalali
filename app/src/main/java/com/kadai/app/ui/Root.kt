package com.kadai.app.ui

import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material.icons.rounded.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarData
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarVisuals
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.navigation.NavController
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.kadai.app.R
import com.kadai.app.feature.bill.billScreens
import com.kadai.app.feature.brain.brainScreens
import com.kadai.app.feature.edit.editScreens
import com.kadai.app.feature.money.moneyScreens
import com.kadai.app.feature.scan.scanScreens
import com.kadai.app.feature.setup.setupScreens
import com.kadai.app.feature.shelf.shelfScreens
import com.kadai.app.feature.voice.voiceScreens
import com.kadai.app.kadai
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** What a message means, told by its colour and its sign. All three are dark enough for white words. */
enum class Tone(val color: Color, val icon: ImageVector) {
    DONE(Ink.greenText, Icons.Rounded.CheckCircle),
    WARN(Ink.amberText, Icons.Rounded.Info),
    FAILED(Ink.redText, Icons.Rounded.Error),
}

internal class Message(override val message: String, val tone: Tone, override val actionLabel: String?) : SnackbarVisuals {
    override val withDismissAction = false
    override val duration = if (actionLabel != null) SnackbarDuration.Long else SnackbarDuration.Short
}

/** Short messages at the bottom, with Undo when a change can be taken back. */
class Toasts(private val host: SnackbarHostState, private val scope: CoroutineScope, private val undoLabel: String) {
    /** It is done. */
    fun say(text: String, onUndo: (() -> Unit)? = null) = show(text, Tone.DONE, onUndo)

    /** Nothing broke, but the person has to do or know something first. */
    fun warn(text: String) = show(text, Tone.WARN)

    /** It did not work. */
    fun failed(text: String) = show(text, Tone.FAILED)

    private fun show(text: String, tone: Tone, onUndo: (() -> Unit)? = null) {
        scope.launch {
            host.currentSnackbarData?.dismiss()
            val r = host.showSnackbar(Message(text, tone, if (onUndo != null) undoLabel else null))
            if (r == SnackbarResult.ActionPerformed) onUndo?.invoke()
        }
    }
}

val LocalToasts = staticCompositionLocalOf<Toasts> { error("Only inside KadaiRoot") }

private class Tab(val route: String, val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab(Go.SHELF, R.string.tab_shelf, Icons.Rounded.Storefront),
    Tab(Go.TODAY, R.string.tab_today, Icons.Rounded.WbSunny),
    Tab(Go.CREDIT, R.string.tab_credit, Icons.Rounded.MenuBook),
    Tab(Go.MONEY, R.string.tab_money, Icons.Rounded.AccountBalanceWallet),
)

/** Switches to a tab, keeping where the person was in it. */
fun NavController.openTab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

/**
 * Drops touches until the screen being opened has fully arrived. The one leaving can still be touched while it
 * fades, so without this a quick second tap would go back twice, leaving an empty app, or open two screens.
 */
private fun Modifier.touchWhenArrived(nav: NavController) = pointerInput(nav) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (nav.currentBackStackEntry?.lifecycle?.currentState != Lifecycle.State.RESUMED) event.changes.forEach { it.consume() }
        }
    }
}

@Composable
fun KadaiRoot() {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val host = remember { SnackbarHostState() }
    val undo = stringResource(R.string.undo)
    val scope = rememberCoroutineScope()
    val toasts = remember(undo) { Toasts(host, scope, undo) }
    val window = LocalActivity.current?.window
    val onTab = tabs.any { it.route == route }
    // Only the welcome has a dark top, so the clock and battery are white there and dark everywhere else.
    val darkTop = route == Go.WELCOME
    val whiteTop = onTab || route == Go.GROUP
    if (window != null) SideEffect { WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = !darkTop }
    val start = if (kadai().prefs.setupDone) Go.SHELF else Go.WELCOME

    CompositionLocalProvider(LocalToasts provides toasts) {
        Column(Modifier.fillMaxSize().background(if (darkTop || onTab) Ink.paper else Ink.wall).navigationBarsPadding().imePadding().background(if (darkTop) Ink.brand else if (whiteTop) Ink.paper else Ink.wall).statusBarsPadding().touchWhenArrived(nav)) {
            Box(Modifier.weight(1f).background(Ink.wall)) {
                NavHost(
                    nav, start, Modifier.fillMaxSize(),
                    enterTransition = { fadeIn(tween(140)) + slideInVertically(tween(180)) { it / 24 } },
                    exitTransition = { fadeOut(tween(90)) },
                    popEnterTransition = { fadeIn(tween(140)) },
                    popExitTransition = { fadeOut(tween(90)) },
                ) {
                    shelfScreens(nav); editScreens(nav); scanScreens(nav); billScreens(nav)
                    moneyScreens(nav); brainScreens(nav); voiceScreens(nav); setupScreens(nav)
                }
                // Under the title: at the bottom it would cover the button the owner needs next.
                SnackbarHost(host, Modifier.align(Alignment.TopCenter).padding(top = 56.dp)) { Said(it) }
            }
            if (onTab) Tabs(route) { if (it == Go.SCAN) nav.navigate(it) else nav.openTab(it) }
        }
    }
}

@Composable
internal fun Said(data: SnackbarData) =
    ToastBar(data.visuals.message, (data.visuals as? Message)?.tone ?: Tone.DONE, data.visuals.actionLabel, data::performAction)

/** Our text styles carry their own dark colour, so the words on this coloured strip must say theirs. */
@Composable
fun ToastBar(text: String, tone: Tone, action: String?, onAction: () -> Unit) = Row(
    Modifier.padding(10.dp).fillMaxWidth().background(tone.color, RoundedCornerShape(14.dp)).heightIn(min = 54.dp).padding(start = 14.dp, end = 6.dp),
    Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
) {
    Icon(tone.icon, null, Modifier.size(24.dp), Color.White)
    Text(text, Modifier.weight(1f).padding(vertical = 10.dp), style = MaterialTheme.typography.titleSmall, color = Color.White)
    if (action != null) TextButton(onAction, Modifier.heightIn(min = 48.dp)) {
        Text(action, style = MaterialTheme.typography.titleSmall, color = Color.White, textDecoration = TextDecoration.Underline)
    }
}

@Composable
private fun Tabs(current: String?, open: (String) -> Unit) = Row(
    Modifier.fillMaxWidth().background(Ink.paper).height(68.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically,
) {
    tabs.take(2).forEach { TabItem(it, it.route == current, Modifier.weight(1f)) { open(it.route) } }
    Box(
        Modifier.padding(horizontal = 4.dp).size(76.dp, 54.dp).background(Ink.brand, RoundedCornerShape(18.dp)).clickable(role = Role.Button) { open(Go.SCAN) },
        Alignment.Center,
    ) { Icon(Icons.Rounded.QrCodeScanner, stringResource(R.string.scan), Modifier.size(32.dp), Color.White) }
    tabs.drop(2).forEach { TabItem(it, it.route == current, Modifier.weight(1f)) { open(it.route) } }
}

@Composable
private fun TabItem(tab: Tab, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val color = if (selected) Ink.brand else Color(0xFF6B7774)
    Column(modifier.height(68.dp).clickable(role = Role.Tab, onClick = onClick), Arrangement.Center, Alignment.CenterHorizontally) {
        Icon(tab.icon, null, Modifier.size(27.dp), color)
        Text(stringResource(tab.label), style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}
