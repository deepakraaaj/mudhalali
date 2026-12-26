package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.shelf.*
import com.kadai.app.ui.Go
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Prices that change every morning, on the first page. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class DailyTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<KadaiApp>()
    private val shop get() = app.shop

    @Before fun english() { app.prefs.language = "en" }
    @After fun close() = app.db.close()

    private fun veg(name: String, price: Long) = runBlocking { shop.saveProduct(Product(nameEn = name, unit = SellUnit.KG, category = "VEG", pricePaise = price)) }
    private fun product(name: String) = runBlocking { app.db.shelf().daily(ALWAYS_DAILY).first() }.firstOrNull { it.nameEn == name }

    @Test fun `the usual four come first and the rest of the vegetables follow`() {
        veg("Carrot", 40_00); veg("Tomato", 30_00)
        runBlocking { shop.saveProduct(Product(nameEn = "Toor dal", category = "DAL", pricePaise = 1)) }
        val always = app.readStarter().filter { it.nameEn in ALWAYS_DAILY }.sortedBy { ALWAYS_DAILY.indexOf(it.nameEn) }
        val list = dailyList(runBlocking { app.db.shelf().daily(ALWAYS_DAILY).first() }, always)
        assertEquals(ALWAYS_DAILY + "Carrot", list.map { it.product.nameEn })
        assertEquals(listOf(true, true, false, true, false), list.map { it.starter != null })
    }

    @Test fun `only a new price counts as today's, not another change to the item`() = runBlocking {
        val id = veg("Carrot", 40_00)
        app.db.products().update(shop.product(id).first()!!.copy(priceDay = shop.today() - 1))
        shop.saveProduct(shop.product(id).first()!!.copy(nameEn = "Ooty carrot"))
        assertEquals(shop.today() - 1, shop.product(id).first()!!.priceDay)
        shop.setPrice(id, 40_00)
        assertEquals("the same price, said again today", shop.today(), shop.product(id).first()!!.priceDay)
    }

    @Test fun `the morning round goes from one old price to the next`() {
        for ((name, price) in listOf("Tomato" to 30_00L, "Carrot" to 40_00L)) veg(name, price).let { id ->
            runBlocking { app.db.products().update(shop.product(id).first()!!.copy(priceDay = shop.today() - 1)) }
        }
        phone.show { val nav = rememberNavController(); NavHost(nav, Go.SHELF) { shelfScreens(nav) } }
        fun seen(text: String) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        val egg = hasContentDescription("Eggs", substring = true)
        phone.waitUntil(5_000) { phone.onAllNodes(egg).fetchSemanticsNodes().isNotEmpty() }
        phone.photos(); phone.shot("daily-front")
        phone.onNode(egg).performClick(); seen("Save")
        phone.onNodeWithText("7").performClick(); phone.onNodeWithText("Save").performClick()
        seen("Same ₹30"); phone.onNodeWithText("3").performClick(); phone.onNodeWithText("5").performClick(); phone.onNodeWithText("Save").performClick()
        seen("Same ₹40"); phone.onNodeWithText("Same ₹40").performClick()
        phone.waitUntil(5_000) { listOf("Eggs", "Tomato", "Carrot").all { product(it)?.priceDay == shop.today() } }
        assertEquals(listOf(7_00L, 35_00L, 40_00L), listOf("Eggs", "Tomato", "Carrot").map { product(it)!!.pricePaise })
        assertEquals("tomato is not added twice", 3, runBlocking { app.db.products().count().first() })
    }

    /** What the message bar says after setting the price of eggs, with [others] already priced today. */
    private fun afterEggs(others: List<String>): String {
        others.forEach { veg(it, 30_00) }
        val host = androidx.compose.material3.SnackbarHostState()
        phone.runOnUiThread { phone.activity.setContent {
            val toasts = com.kadai.app.ui.Toasts(host, androidx.compose.runtime.rememberCoroutineScope(), "Undo")
            com.kadai.app.ui.KadaiTheme { androidx.compose.runtime.CompositionLocalProvider(com.kadai.app.ui.LocalToasts provides toasts) {
                val nav = rememberNavController(); NavHost(nav, Go.SHELF) { shelfScreens(nav) }
            } }
        } }
        val egg = hasContentDescription("Eggs", substring = true)
        phone.waitUntil(5_000) { phone.onAllNodes(egg).fetchSemanticsNodes().isNotEmpty() }
        phone.onNode(egg).performClick()
        phone.waitUntil(5_000) { phone.onAllNodesWithText("Save").fetchSemanticsNodes().isNotEmpty() }
        phone.onNodeWithText("7").performClick(); phone.onNodeWithText("Save").performClick()
        phone.waitUntil(5_000) { phone.waitForIdle(); host.currentSnackbarData != null }
        return host.currentSnackbarData!!.visuals.message
    }

    @Test fun `it does not say all are set while onion has no price`() = assertEquals("Saved", afterEggs(emptyList()))
    @Test fun `it says all are set when they are`() = assertEquals("All of today's prices are set", afterEggs(ALWAYS_DAILY - "Eggs"))
}
