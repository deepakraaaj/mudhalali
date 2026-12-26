package com.kadai.app.feature.setup

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.composable
import com.kadai.app.ui.Go
import com.kadai.app.ui.MoneyLock

/** Places only this feature opens. */
internal const val PRICES = "pick/prices"
internal const val PIN = "settings/pin/{task}"
internal fun pin(task: PinTask) = "settings/pin/$task"
internal const val RESTORE = "settings/restore"
internal const val ABOUT = "settings/about"

fun NavGraphBuilder.setupScreens(nav: NavController) {
    composable(Go.WELCOME) { WelcomeRoute(nav) }
    composable(Go.PICK) { PickRoute(nav) }
    composable(PRICES) { PriceRoute(nav) }
    composable(Go.SETTINGS) { SettingsRoute(nav) }
    composable(PIN) { PinRoute(PinTask.valueOf(it.arguments?.getString("task")!!), nav) }
    composable(RESTORE) { MoneyLock { RestoreRoute(nav) } }
    composable(ABOUT) { AboutScreen { nav.popBackStack() } }
}
