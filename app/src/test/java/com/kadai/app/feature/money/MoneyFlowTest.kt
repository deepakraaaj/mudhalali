package com.kadai.app.feature.money

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kadai.app.KadaiApp
import com.kadai.app.SMALL_PHONE
import com.kadai.app.data.*
import com.kadai.app.kadai
import com.kadai.app.show
import com.kadai.app.ui.Go
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The real screens on the real database: tap through the main jobs. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class MoneyFlowTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private lateinit var nav: NavHostController
    private val shop get() = phone.activity.kadai.shop

    private fun open(route: String) {
        phone.show { nav = rememberNavController(); NavHost(nav, "start") { composable("start") {}; moneyScreens(nav); composable(Go.SALESMAN) {} } }
        phone.waitForIdle(); go(route)
    }
    private fun go(route: String) { phone.runOnUiThread { nav.navigate(route) }; phone.waitForIdle() }
    private fun see(text: String) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) { see(text); phone.onAllNodesWithText(text).fetchSemanticsNodes(); phone.onNodeWithText(text).performClick(); phone.waitForIdle() }
    private fun keys(text: String) = text.forEach { tap("$it") }
    /** waitUntil alone never runs what is queued for the main thread, such as leaving the page after a save, so that is run before each look. */
    private fun eventually(check: suspend () -> Boolean) = phone.waitUntil(5_000) { phone.waitForIdle(); runBlocking { check() } }

    @Test fun `add a person with an old balance, then take a payment`() {
        open(Go.CREDIT); tap("New person")
        phone.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Name")).performTextInput("Ravi")
        phone.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("Balance in the old notebook ₹")).performTextInput("500")
        tap("Save"); see("₹500")
        tap("Got money"); tap("All of it ₹500"); tap("Cash")
        eventually { shop.people(PartyKind.CUSTOMER).first().single().balancePaise == 0L }
        see("Nothing owed")
        assertEquals(500_00L, runBlocking { shop.day(shop.today()).first().totals.creditReceivedCash })
    }

    @Test fun `quick writing from the list`() {
        val id = runBlocking { shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Mala")) }
        open(Go.CREDIT); see("Mala")
        phone.onNodeWithContentDescription("Write in the book").performClick(); phone.waitForIdle()
        keys("75"); tap("Gave goods on credit")
        eventually { shop.party(id).first()!!.balancePaise == 75_00L }
    }

    @Test fun `close the first day, then correct it`() {
        open(Go.CLOSE_DAY + "?day=${shop.today()}")
        see("How much cash was in the box in the morning?"); keys("1000"); tap("Next")
        see("How much cash is in the box now?"); tap("Count notes"); keys("9"); see("₹4,500"); tap("Next")
        see("How much came by UPI in all?"); keys("250"); tap("See the sales")
        see("Total sales"); see("₹3,750"); tap("Save")
        eventually { shop.day(shop.today()).first().result.total == 3_750_00L }
        eventually { nav.currentDestination?.route == "start" }

        go(Go.CLOSE_DAY + "?day=${shop.today()}"); see("₹4,500")
        see("Open this day again"); phone.onNodeWithText("Open this day again").performScrollTo(); tap("Open this day again")
        eventually { shop.day(shop.today()).first().count == null }
    }

    @Test fun `a count that cannot be right shows causes, not negative sales`() {
        open(Go.CLOSE_DAY + "?day=${shop.today()}")
        keys("1000"); tap("Next"); see("How much cash is in the box now?"); keys("400"); tap("Next"); see("How much came by UPI in all?"); tap("No UPI"); tap("See the sales")
        see("Something was probably not written down"); assertEquals(0, phone.onAllNodesWithText("-₹600").fetchSemanticsNodes().size)
        tap("An expense was not written"); see("Rent"); keys("600"); tap("Cash")
        see("Total sales"); see("₹0")
    }

    @Test fun `every address opens`() {
        val agency = runBlocking { shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency", visitDays = 1), 900_00) }
        open(Go.SUPPLIERS); see("Agency")
        go(Go.party(agency)); see("Get ready for the visit")
        go(Go.editParty("SUPPLIER", agency)); see("Change details")
        go(Go.editParty("SUPPLIER")); see("New supplier")
        go(newParty(PartyKind.CUSTOMER, "A & B")); see("A & B")
        go(Go.MONEY); see("Close the day")
        go(Go.CLOSE_DAY); phone.waitUntil(5_000) { phone.onAllNodesWithText("How much cash was in the box in the morning?").fetchSemanticsNodes().isNotEmpty() }
    }
}
