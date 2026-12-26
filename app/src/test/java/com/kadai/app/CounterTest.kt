package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.shelf.*
import com.kadai.app.ui.Go
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Sweet jars, counter boxes and hanging strips: when to fill, when to buy. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class CounterTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<KadaiApp>()
    private val shop get() = app.shop

    @Before fun english() { app.prefs.language = "en" }

    private fun add(name: String, shape: PackShape, full: Int?, pieces: Int?, color: Int = 0xC06A1E, category: String = "SWEET", size: String = "") = runBlocking {
        val packs = listOfNotNull(full?.let { Pack(0, 0, PackKind.valueOf(shape.name), it * 1000L) })
        shop.saveProduct(Product(nameEn = name, shape = shape, category = category, sizeLabel = size, pricePaise = 1_00, color = color), packs).also { id -> if (pieces != null) shop.setCount(id, pieces * 1000L) }
    }
    private fun all() = runBlocking { shop.counter().first() }
    private fun one(id: Long) = all().single { it.product.id == id }
    private fun state(id: Long) = one(id).run { Triple(need, openMilli / 1000, spare) }

    @Test fun `the jar in use empties first, then the next one from inside`() {
        val id = add("Orange candy", PackShape.JAR, 100, 300)
        assertEquals(Triple(Need.FINE, 100L, 2L), state(id))
        runBlocking { shop.sell(id, 74_000, PayMode.CASH, null, 74_00) }
        assertEquals("just over a quarter", Triple(Need.FINE, 26L, 2L), state(id))
        runBlocking { shop.sell(id, 1_000, PayMode.CASH, null, 1_00) }
        assertEquals(Triple(Need.FILL, 25L, 2L), state(id))
        runBlocking { shop.dismiss(one(id).fillKey, 365) }
        assertEquals("filled: full again, one less inside", Triple(Need.FINE, 100L, 1L), state(id))
        runBlocking { shop.sell(id, 100_000, PayMode.CASH, null, 100_00) }
        assertEquals("the next time is asked again", Triple(Need.FILL, 25L, 1L), state(id))
        runBlocking { shop.dismiss(one(id).fillKey, 365); shop.addStock(id, 100_000) }
        assertEquals("and after a delivery", Triple(Need.FILL, 25L, 2L), state(id))
        runBlocking { shop.setCount(id, 25_000) }
        assertEquals("nothing inside to fill it from", Triple(Need.BUY, 25L, 0L), state(id))
        runBlocking { shop.setCount(id, 0) }
        assertEquals(Triple(Need.BUY, 0L, 0L), state(id))
    }

    @Test fun `only jars, sweet boxes and strips are here, and an unknown one is asked`() {
        add("Orange candy", PackShape.JAR, null, 40); add("Dairy Milk", PackShape.BOX, 24, null)
        add("Lays potato chips", PackShape.SARAM, 12, 12, category = "SNACK", size = "₹10")
        add("Sunflower oil", PackShape.JAR, null, 2, category = "OIL", size = "5 litre"); add("Mosquito coil", PackShape.BOX, 10, 5, category = "CLEAN")
        assertEquals(mapOf("Orange candy" to Need.ASK, "Dairy Milk" to Need.ASK, "Lays potato chips" to Need.FINE), all().associate { it.product.nameEn to it.need })
    }

    @Test fun `a look gives the total`() {
        assertEquals(250_000, counterTotal(100_000, 2, 2)); assertEquals(3_000, counterTotal(12_000, 1, 0))
        assertEquals("whole pieces", 2_000, counterTotal(10_000, 1, 0)); assertEquals("a little is never none", 1_000, counterTotal(3_000, 1, 0))
        assertEquals(24_000, counterTotal(12_000, 0, 2))
    }

    @Test fun `from the front page, two taps say how full a jar is`() {
        val id = add("Orange candy", PackShape.JAR, null, null)
        phone.show { val nav = rememberNavController(); NavHost(nav, Go.SHELF) { shelfScreens(nav) } }
        fun seen(text: String) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        seen("Jars and hanging packets"); phone.onNodeWithText("Jars and hanging packets").performClick()
        seen("How full?"); phone.onNodeWithText("Orange candy").performClick()
        seen("100"); phone.onNodeWithText("100").performClick()
        seen("Half"); phone.onNodeWithText("Half").performClick(); phone.onNodeWithContentDescription("One more").performClick()
        phone.onNodeWithText("Save: about 150").performClick()
        phone.waitUntil(5_000) { state(id) == Triple(Need.FINE, 50L, 1L) }
        assertEquals(listOf(PackKind.JAR to 100_000L), runBlocking { shop.packs(id).first() }.map { it.kind to it.holdsMilli })
    }

    @Test fun pictures() {
        val candy = add("Orange candy", PackShape.JAR, 100, 220); add("Eclairs", PackShape.JAR, 100, 60, 0x5A3A78); add("Honey candy", PackShape.JAR, 100, 10, 0xB8402A); add("Pulse", PackShape.JAR, null, null, 0x6E8A2A)
        add("Dairy Milk", PackShape.BOX, 24, 14, 0x4A2F78); add("KitKat", PackShape.BOX, 24, 100, 0xA8282A)
        add("Lays potato chips", PackShape.SARAM, 12, 15, 0xC9A21A, "SNACK", "₹10"); add("Kurkure masala puffs", PackShape.SARAM, 12, 8, 0xD8641E, "SNACK", "₹10"); add("Clinic Plus shampoo", PackShape.SARAM, 16, 0, 0x2F6FB0, "BATH", "₹2")
        val items = all()
        for (lang in listOf("en", "ta")) { phone.show { CounterContent(items, lang, {}, {}) {} }; phone.waitForIdle(); phone.shot("counter-$lang") }
        phone.show { CounterSheet(one(candy), "ta", {}) { _, _ -> } }; phone.waitForIdle(); phone.shot("counter-sheet")
        phone.show { val nav = rememberNavController(); NavHost(nav, Go.SHELF) { shelfScreens(nav) } }
        phone.waitUntil(5_000) { phone.onAllNodesWithText("Jars and hanging packets").fetchSemanticsNodes().isNotEmpty() }; phone.photos(); phone.shot("counter-home")
    }
}
