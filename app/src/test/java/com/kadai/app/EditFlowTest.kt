package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.material3.Text
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.kadai.app.data.*
import com.kadai.app.feature.edit.editScreens
import com.kadai.app.ui.Go
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The real screens, view models and database, tapped the way an owner would. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class EditFlowTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private lateinit var nav: NavHostController
    private val shop get() = (phone.activity.application as KadaiApp).shop

    @Before fun open() {
        phone.show {
            nav = rememberNavController()
            NavHost(nav, "home") {
                composable("home") { Text("home") }
                composable(Go.PRODUCT) { Text("product ${it.arguments?.getString("id")}") }
                composable(Go.EXPIRY) { Text("expiry ${it.arguments?.getString("batch")}") }
                editScreens(nav)
            }
        }
        phone.waitForIdle()
    }

    private fun go(route: String) { phone.runOnUiThread { nav.navigate(route) }; phone.waitForIdle() }
    private fun see(text: String) = phone.waitUntil(5000) { phone.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) { see(text); phone.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick(); phone.waitForIdle() }
    private fun product(name: String) = runBlocking { shop.find(name).single() }

    private fun shampoo(barcode: String? = null) = runBlocking {
        val id = shop.saveProduct(
            Product(nameEn = "Shampoo", pricePaise = 100, barcode = barcode),
            listOf(Pack(0, 0, PackKind.SARAM, 16_000, 1500), Pack(0, 0, PackKind.BOX, 160_000)),
        )
        shop.addStock(id, 16_000, 90)
        id
    }

    private fun type(label: String, text: String) { phone.onNode(hasSetTextAction() and hasText(label)).performScrollTo().performTextInput(text); phone.waitForIdle() }

    @Test fun `name, photo, price, how many, done, and the group is found by itself`() {
        go(Go.edit())
        type("Name in English", "Bru coffee"); see("Tea, coffee")
        tap("Next"); see("Find photo"); tap("Photo later"); tap("9"); tap("5"); tap("Next"); tap("1"); tap("2"); tap("Put on shelf")
        see("home")
        val p = product("bru")
        assertEquals(9_500L, p.pricePaise); assertEquals(12_000L, p.stockMilli); assertEquals("TEA", p.category)
    }

    @Test fun `the owner's own group and brand win over the guess`() {
        runBlocking { shop.saveProduct(Product(nameEn = "Toor dal", category = "DAL", brand = "Murugan Mills")) }
        go(Go.edit(name = "Bru coffee")); see("Tea, coffee")
        tap("Group"); phone.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Dal, pulses")); tap("Dal, pulses")
        tap("Brand"); see("Udhaiyam"); tap("Murugan Mills")
        type("Size, like 500 g or ₹10", "1 kg") // typing on does not bring the guess back
        tap("Brand"); phone.onNode(hasSetTextAction()).performTextReplacement(" udhaiyam "); tap("OK"); see("Udhaiyam")
        tap("Next"); tap("Photo later"); tap("Price later"); tap("Put on shelf"); see("home")
        val p = product("bru"); assertEquals("DAL", p.category); assertEquals("Udhaiyam", p.brand)
    }

    @Test fun `an item without a group is saved and still found`() {
        go(Go.edit(name = "Zyx")); tap("Next"); tap("Photo later"); tap("Price later"); tap("Put on shelf"); see("home")
        assertEquals("", product("zyx").category)
        assertEquals(listOf(""), runBlocking { shop.db.shelf().groups().first() }.map { it.name })
    }

    @Test fun `find photo opens from the picture step and from the list, and goes back`() {
        val id = shampoo()
        go(Go.edit(id)); tap("Find photo"); see("Use this picture")
        phone.onNodeWithContentDescription("Back").performClick(); see("Change item")
    }

    @Test fun `a new item with a saram and a box of saram, counted in boxes`() {
        go(Go.edit(name = "Clinic Plus"))
        tap("Next"); tap("Photo later"); tap("1"); tap("Next")
        tap("Saram, box")
        tap("saram"); tap("1"); tap("6"); see("1 saram = 16 sachets"); tap("OK")
        tap("box"); tap("8"); see("1 box = 8 saram = 128 sachets"); tap("OK"); tap("OK")
        tap("box"); tap("2"); see("2 box = 256 sachets"); tap("Put on shelf")
        see("home")
        val p = product("clinic")
        assertEquals(256_000L, p.stockMilli)
        assertEquals(listOf(16_000L, 128_000L), runBlocking { shop.packs(p.id).first() }.map { it.holdsMilli })
    }

    @Test fun `scanning a known code opens the item instead of adding it twice`() {
        val id = shampoo("111")
        go(Go.edit(barcode = "111"))
        see("product $id")
        phone.runOnUiThread { nav.popBackStack() }
        see("home")
    }

    @Test fun `adding two boxes with their cost and going on to photograph the date`() {
        val id = shampoo()
        go(Go.edit(id))
        tap("Add stock"); tap("box"); tap("2"); tap("Buying price ₹0.90"); tap("box"); tap("1"); tap("6"); tap("0"); tap("OK")
        tap("Next"); tap("Photograph the date")
        val batch = runBlocking { shop.batches(id).first() }.single { it.qtyMilli == 320_000L }
        see("expiry ${batch.id}")
        assertEquals(100L, batch.costPaise); assertEquals(336_000L, product("shampoo").stockMilli)
    }

    @Test fun `changing a price saves only when asked`() {
        val id = shampoo()
        go(Go.edit(id))
        tap("Selling price"); phone.onNodeWithContentDescription("Delete").performClick(); tap("2"); tap("OK")
        phone.onNodeWithContentDescription("Back").performClick()
        tap("Do not save"); see("home")
        assertEquals(100L, product("shampoo").pricePaise)
        go(Go.edit(id))
        tap("Selling price"); phone.onNodeWithContentDescription("Delete").performClick(); tap("2"); tap("OK"); tap("Save"); see("home")
        val p = product("shampoo")
        assertEquals(200L, p.pricePaise); assertEquals(16_000L, p.stockMilli); assertEquals(90L, p.costPaise)
    }

    @Test fun `removing an item asks first`() {
        val id = shampoo("111")
        go(Go.edit(id)); see("Change item")
        phone.onNodeWithText("Remove this item").performScrollTo().performClick(); see("Remove Shampoo from the shop?"); tap("Delete"); see("home")
        assertNull(runBlocking { shop.findBarcode("111") })
    }

    @Test fun `asks are noted, counted and removed`() {
        go(Go.ASKS)
        repeat(2) { phone.onNode(hasSetTextAction()).performTextInput("Boost"); tap("Note it") }
        see("Asked 2 times"); tap("Bought")
        phone.waitUntil(5000) { phone.onAllNodesWithText("Boost").fetchSemanticsNodes().isEmpty() }
        assertEquals(emptyList<MissedAsk>(), runBlocking { shop.asks().first() })
    }

    @Test fun `counting writes only what was answered`() {
        val old = Shop(shop.db, java.time.Clock.offset(java.time.Clock.systemDefaultZone(), java.time.Duration.ofDays(-20)))
        val (tea, salt) = runBlocking { listOf("Tea", "Salt").map { n -> old.saveProduct(Product(nameEn = n)).also { old.addStock(it, 14_000) } } }
        go(Go.count())
        tap("12"); tap("Skip"); tap("Save"); see("home")
        val (a, b) = runBlocking { listOf(tea, salt).map { shop.product(it).first()!! } }
        assertEquals(12_000L, a.stockMilli); assertEquals(14_000L, b.stockMilli)
        assertTrue(a.countedAt!! > b.countedAt!!)
    }
}
