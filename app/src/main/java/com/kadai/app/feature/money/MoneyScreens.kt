package com.kadai.app.feature.money

import android.net.Uri
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.composable
import androidx.navigation.navArgument
import com.kadai.app.data.PartyKind
import com.kadai.app.ui.Go
import com.kadai.app.ui.MoneyLock

/** Go.CLOSE_DAY with the day already chosen. */
fun closeDay(day: Long) = "${Go.CLOSE_DAY}?day=$day"

/** Go.editParty for someone new, with the name that was searched for. */
fun newParty(kind: PartyKind, name: String) = Go.editParty(kind.name) + "&name=" + Uri.encode(name)

fun NavGraphBuilder.moneyScreens(nav: NavController) {
    composable(Go.CREDIT) { CreditScreen(nav) }
    composable(Go.SUPPLIERS) { MoneyLock { SuppliersScreen(nav) } }
    composable(Go.PARTY, listOf(navArgument("id") { type = NavType.LongType })) { PartyScreen(it.arguments!!.getLong("id"), nav) }
    composable(
        Go.EDIT_PARTY + "&name={name}",
        listOf(
            navArgument("id") { type = NavType.LongType; defaultValue = 0L }, navArgument("kind") { defaultValue = PartyKind.CUSTOMER.name },
            navArgument("name") { defaultValue = "" },
        ),
    ) {
        val args = it.arguments!!
        EditPartyScreen(args.getLong("id"), PartyKind.entries.firstOrNull { k -> k.name.equals(args.getString("kind"), true) } ?: PartyKind.CUSTOMER, args.getString("name").orEmpty(), nav)
    }
    composable(Go.MONEY) { MoneyLock { MoneyScreen(nav) } }
    composable(Go.CLOSE_DAY + "?day={day}", listOf(navArgument("day") { type = NavType.LongType; defaultValue = 0L })) {
        MoneyLock { CloseDayScreen(it.arguments!!.getLong("day").takeIf { d -> d > 0 }, nav) }
    }
}
