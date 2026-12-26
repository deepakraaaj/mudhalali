package com.kadai.app.feature.edit

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kadai.app.ui.Go

fun NavGraphBuilder.editScreens(nav: NavController) {
    composable(
        Go.EDIT,
        listOf(
            navArgument("id") { type = NavType.LongType; defaultValue = 0L },
            navArgument("barcode") { defaultValue = "" },
            navArgument("name") { defaultValue = "" },
            navArgument("stock") { type = NavType.BoolType; defaultValue = false },
        ),
    ) {
        val args = it.arguments!!
        EditRoute(nav, args.getLong("id"), args.getString("barcode").orEmpty(), args.getString("name").orEmpty(), args.getBoolean("stock"))
    }
    composable(Go.FIND_PHOTO, listOf(navArgument("id") { type = NavType.LongType })) { FindPhotoRoute(nav, it.arguments!!.getLong("id")) }
    composable(Go.COUNT, listOf(navArgument("ids") { defaultValue = "" })) { CountRoute(nav) }
    composable(Go.ASKS) { AsksRoute(nav) }
}
