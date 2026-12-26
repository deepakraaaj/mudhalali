package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.shelf.shelfScreens
import com.kadai.app.feature.edit.setPhoto
import com.kadai.app.ui.Go
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real screens on a real database: what a tap does to stock and money. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class ShelfFlowTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<KadaiApp>()
    private val shop get() = app.shop

    @After fun close() = app.db.close()

    private var at: String? = null
    private fun open(route: String) = phone.show {
        val nav = rememberNavController()
        NavHost(nav, route) { shelfScreens(nav); composable(Go.EDIT) { }; composable(Go.FIND_PHOTO) { } }
        at = nav.currentBackStackEntryAsState().value?.destination?.route
    }
    private fun see(text: String) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) { see(text); phone.onNodeWithText(text).performClick() }
    private fun stockBecomes(id: Long, milli: Long) = phone.waitUntil(5_000) { phone.waitForIdle(); runBlocking { shop.product(id).first()!!.stockMilli } == milli }

    private fun add(price: Long, expiry: Long? = null) = runBlocking {
        val id = shop.saveProduct(
            Product(nameEn = "Shampoo", nameTa = "ஷாம்பு", shape = PackShape.SARAM, pricePaise = price),
            listOf(Pack(0, 0, PackKind.SARAM, 16_000, 1500)),
        )
        shop.addStock(id, 40_000, 83, expiry); id
    }

    @Test fun `one tap sells one and undo puts it back`() {
        val id = add(100); open(Go.product(id))
        tap("Sold ₹1"); stockBecomes(id, 39_000)
        tap("Undo"); stockBecomes(id, 40_000)
    }

    @Test fun `a scanned saram starts as one saram`() {
        val id = add(100); val saram = runBlocking { shop.packs(id).first().single().id }
        open(Go.product(id, saram)); tap("Sold ₹15"); stockBecomes(id, 24_000)
    }

    @Test fun `credit to a new name reaches the credit book`() {
        val id = add(100); open(Go.product(id)); tap("Credit"); see("For whom")
        phone.onNode(hasSetTextAction()).performTextInput("Ravi"); tap("Add new: Ravi"); stockBecomes(id, 39_000)
        assertEquals(listOf("Ravi" to 100L), runBlocking { shop.people(PartyKind.CUSTOMER).first() }.map { it.name to it.balancePaise })
    }

    @Test fun `an old credit sale is found on the item and taken back, from the book too`() {
        val id = add(100); val ravi = runBlocking { shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi")).also { shop.sell(id, 2_000, PayMode.CREDIT, it, 200) } }
        open(Go.product(id)); see("Sold 2 for ₹2")
        phone.onAllNodesWithContentDescription("Undo")[0].performScrollTo().performClick()
        see("₹2 comes off what Ravi owes"); see("2 goes back on the shelf"); tap("Undo"); stockBecomes(id, 40_000)
        assertEquals(0L, runBlocking { shop.party(ravi).first()!!.balancePaise })
    }

    @Test fun `an item without a photo offers to find one, and an old photo comes back`() {
        val id = add(100); open(Go.product(id)); tap("Find photo")
        phone.waitUntil(5_000) { at == Go.FIND_PHOTO }
        val undo = runBlocking { shop.setPhoto(id, "/a.webp").also { assertEquals("/a.webp", shop.product(id).first()!!.photoPath) } }
        runBlocking { undo(); assertEquals(null, shop.product(id).first()!!.photoPath); assertEquals(40_000L, shop.product(id).first()!!.stockMilli) }
    }

    @Test fun `without a price it asks once and saves it`() {
        val id = add(0); open(Go.product(id)); tap("Set the price"); see("What is the price")
        phone.onNodeWithText("7").performClick(); tap("Save"); tap("Sold ₹7"); stockBecomes(id, 39_000)
        assertEquals(700L, runBlocking { shop.product(id).first()!!.pricePaise })
    }

    @Test fun `expired stock is not sold without asking`() {
        val id = add(100, shop.today() - 1); open(Go.product(id)); tap("Sold ₹1"); see("against the law")
        assertEquals(40_000L, runBlocking { shop.product(id).first()!!.stockMilli })
        phone.onNodeWithText("Throw away 2 saram + 8").performScrollTo().performClick(); stockBecomes(id, 0)
    }

    @Test fun `the shelf finds by Tamil and notes what was asked for`() {
        add(100); open(Go.SHELF)
        phone.onNode(hasSetTextAction()).performTextInput("ஷாம்")
        phone.waitUntil(5_000) { runCatching { phone.onNodeWithContentDescription("ஷாம்பு", substring = true).assertExists() }.isSuccess }
        phone.onNode(hasSetTextAction()).performTextInput(" bru"); see("is not on your shelf"); tap("A customer asked for it")
        phone.waitUntil(5_000) { phone.waitForIdle(); runBlocking { shop.asks().first() }.map { it.text } == listOf("ஷாம் bru") }
    }
}
