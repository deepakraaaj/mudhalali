package com.kadai.app.feature.bill

import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kadai.app.ui.Go
import com.kadai.app.ui.MoneyLock

private const val REVIEW = "bill/review/{id}"

fun NavGraphBuilder.billScreens(nav: NavController) {
    composable(Go.BILL) {
        BillCaptureScreen(onBack = { nav.popBackStack() }, onOpen = { nav.navigate("bill/review/$it") })
    }
    composable(REVIEW, listOf(navArgument("id") { type = NavType.LongType })) { entry ->
        // Bills show buying costs. Anyone may take the photo; the owner goes through it.
        MoneyLock {
            BillReviewScreen(
                entry.arguments!!.getLong("id"), onBack = { nav.popBackStack() },
                onDone = { nav.popBackStack(Go.BILL, inclusive = true) }, onExpiry = { nav.navigate(Go.expiry(it)) },
            )
        }
    }
}
