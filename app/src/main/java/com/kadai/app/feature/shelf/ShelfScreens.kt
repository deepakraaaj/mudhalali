package com.kadai.app.feature.shelf

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kadai.app.ui.Go

fun NavGraphBuilder.shelfScreens(nav: NavController) {
    composable(Go.SHELF) { ShelfScreen(nav) }
    composable(Go.ADD, listOf(navArgument("search") { defaultValue = "" })) { AddScreen(nav, it.arguments!!.getString("search")!!) }
    composable(Go.GROUP) { ShelfScreen(nav, it.arguments!!.getString("name")) }
    composable(
        Go.PRODUCT,
        listOf(navArgument("id") { type = NavType.LongType }, navArgument("pack") { type = NavType.LongType; defaultValue = 0L }),
    ) { ProductScreen(nav, it.arguments!!.getLong("id"), it.arguments!!.getLong("pack")) }
}
