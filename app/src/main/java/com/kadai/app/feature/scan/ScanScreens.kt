package com.kadai.app.feature.scan

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kadai.app.ui.Go

fun NavGraphBuilder.scanScreens(nav: NavController) {
    composable(Go.SCAN) { ScanScreen(nav) }
    composable(Go.EXPIRY, listOf(navArgument("batch") { type = NavType.LongType })) { ExpiryScreen(it.arguments!!.getLong("batch"), nav) }
}
