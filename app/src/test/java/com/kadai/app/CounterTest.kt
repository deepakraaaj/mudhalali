package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.edit.editScreens
import com.kadai.app.feature.setup.setupScreens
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

    private fun add(name: String, shape: PackShape, full: Int?, pieces: Int?, color: Int = 0xC06A1E, category: String = "SWEET", size: String = "", picture: String = "", brand: String = "", ta: String = "") = runBlocking {
        val packs = listOfNotNull(full?.let { Pack(0, 0, PackKind.valueOf(shape.name), it * 1000L) })
        shop.saveProduct(Product(nameEn = name, nameTa = ta, lowMilli = full?.let { it * 250L } ?: 20_000, shape = shape, category = category, sizeLabel = size, pricePaise = if (size.startsWith("₹")) size.drop(1).toLong() * 100 else 1_00, color = color, picture = picture, brand = brand), packs).also { id -> if (pieces != null) shop.setCount(id, pieces * 1000L) }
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

    private fun seen(text: String, whole: Boolean = true) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text, substring = !whole).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) { seen(text); phone.onNodeWithText(text).let { runCatching { it.performScrollTo() }; it.performClick() } }
    private fun open(start: String) = phone.show { val nav = rememberNavController(); NavHost(nav, start) { shelfScreens(nav); editScreens(nav); setupScreens(nav) } }

    @Test fun `saying how much a jar holds changes no stock, and can be taken back`() = runBlocking {
        val id = add("Orange candy", PackShape.JAR, 100, 300)
        val undo = shop.setHolds(id, PackKind.JAR, 150_000)
        fun now() = runBlocking { app.db.products().get(id)!!.let { Triple(it.stockMilli, it.lowMilli, app.db.products().packs(id).map { p -> p.holdsMilli }) } }
        assertEquals(Triple(300_000L, 37_000L, listOf(150_000L)), now())
        undo(); assertEquals(Triple(300_000L, 25_000L, listOf(100_000L)), now())
    }

    @Test fun `the count sheet keeps the exact number until a level is touched`() {
        val saved = mutableListOf<Long>()
        val packs = listOf(Pack(1, 1, PackKind.JAR, 100_000))
        phone.show { LevelSheet(Product(1, nameEn = "Orange candy", shape = PackShape.JAR, category = "SWEET", stockMilli = 163_000, countedAt = 1), PackKind.JAR, packs, "en", {}, {}) { saved += it } }
        phone.onNodeWithText("Save").assertIsNotEnabled()
        phone.onNodeWithContentDescription("One more").performClick()
        phone.onNodeWithText("Save: 263").performClick()
        phone.onNodeWithText("Empty").performClick(); phone.onNodeWithText("Open the next jar and fill it").assertExists()
        phone.onNodeWithText("Half").performClick(); phone.onNodeWithText("Save: about 250").performClick()
        assertEquals(listOf(263_000L, 250_000L), saved)
    }

    @Test fun `on its own page a jar is counted by a look`() {
        val id = add("Orange candy", PackShape.JAR, null, null)
        open(Go.group("SWEET"))
        phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription("Orange candy", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        phone.onNode(hasContentDescription("Orange candy", substring = true)).performClick()
        tap("Count"); tap("100"); tap("Half"); phone.onAllNodesWithContentDescription("One more").onLast().performClick()
        tap("Save: about 150")
        phone.waitUntil(5_000) { state(id) == Triple(Need.FINE, 50L, 1L) }
        assertEquals(listOf(PackKind.JAR to 100_000L), runBlocking { shop.packs(id).first() }.map { it.kind to it.holdsMilli })
    }

    @Test fun `two came in means two jars, and what one holds is asked once`() {
        val id = add("Orange candy", PackShape.JAR, null, null)
        open(Go.group("SWEET"))
        fun more(first: Boolean) {
            phone.waitUntil(5_000) { phone.onAllNodesWithText("Add stock").fetchSemanticsNodes().isNotEmpty() }
            tap("Add stock"); if (first) { seen("How many are in one full jar?"); phone.shot("jar-holds"); tap("100") }
            seen("jar"); phone.onNodeWithText("2").performClick(); seen("2 jar = 200", whole = false); phone.photos(); phone.shot("jar-came")
            tap("Next"); tap("Add without a date"); phone.waitForIdle(); phone.shot("jar-after")
        }
        phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription("Orange candy", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        phone.onNode(hasContentDescription("Orange candy", substring = true)).performClick()
        more(true); phone.waitUntil(5_000) { runBlocking { app.db.products().get(id)!!.stockMilli } == 200_000L }
        more(false); phone.waitUntil(5_000) { runBlocking { app.db.products().get(id)!!.stockMilli } == 400_000L }
    }

    @Test fun `what to fill is among the low ones on the front`() {
        add("Orange candy", PackShape.JAR, 100, 220); add("Eclairs", PackShape.JAR, 100, 90)
        open(Go.SHELF)
        phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription("Low, 1")).fetchSemanticsNodes().isNotEmpty() }
        phone.onNodeWithContentDescription("Low, 1").performClick()
        phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription("Fill it", substring = true)).fetchSemanticsNodes().size == 1 }
        phone.onNode(hasContentDescription("Fill it", substring = true)).performClick()
        tap("I filled it")
        phone.waitUntil(5_000) { all().none { it.need == Need.FILL } }
    }

    @Config(qualifiers = "+ta") @Test fun `in Tamil`() {
        app.prefs.language = "ta"
        val candy = add("Orange candy", PackShape.JAR, 100, 220); add("Pulse", PackShape.JAR, 100, 80, 0x6E8A2A)
        open(Go.group("SWEET")); phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription("Pulse", substring = true)).fetchSemanticsNodes().isNotEmpty() }; phone.shot("jars-group-ta")
        phone.show { LevelSheet(runBlocking { app.db.products().get(candy)!! }, PackKind.JAR, listOf(Pack(0, candy, PackKind.JAR, 100_000)), "ta", {}, {}) {} }; phone.photos(); phone.shot("jars-sheet-ta")
        phone.show { HoldsAsk(PackKind.JAR, {}) {} }; phone.waitForIdle(); phone.shot("jars-holds-ta")
        open("product/$candy?pack=0"); phone.waitUntil(5_000) { phone.onAllNodesWithText("₹1").fetchSemanticsNodes().isNotEmpty() }; phone.shot("jars-item-ta")
    }

    @Test fun pictures() {
        val candy = add("Orange candy", PackShape.JAR, 100, 220); add("Eclairs", PackShape.JAR, 100, 60, 0x5A3A78); add("Honey candy", PackShape.JAR, 100, 10, 0xB8402A); add("Pulse", PackShape.JAR, null, null, 0x6E8A2A)
        add("Dairy Milk", PackShape.BOX, 24, 14, 0x4A2F78); add("KitKat", PackShape.BOX, 24, 100, 0xA8282A)
        for (lang in listOf("en")) {
            open(Go.group("SWEET")); phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription("Pulse", substring = true)).fetchSemanticsNodes().isNotEmpty() }
            phone.photos(); phone.shot("jars-group-$lang")
            open(Go.PRODUCT.replace("{id}", "$candy").replace("{pack}", "0")); phone.waitUntil(5_000) { phone.onAllNodesWithText("₹1").fetchSemanticsNodes().isNotEmpty() }
            phone.photos(); phone.shot("jars-item-$lang")
            phone.show { LevelSheet(runBlocking { app.db.products().get(candy)!! }, PackKind.JAR, listOf(Pack(0, candy, PackKind.JAR, 100_000)), lang, {}, {}) {} }; phone.photos(); phone.shot("jars-sheet-$lang")
        }
    }

    @Test fun `one more strip hangs beside the first, and a new brand gets its own place`() {
        fun rows() = rackRows(all()).map { row -> row.items.map { it.product.nameEn } }
        val lays = add("Lays", PackShape.SARAM, 12, 12, category = "SNACK"); add("Orange candy", PackShape.JAR, 100, 50); add("Perk", PackShape.BOX, 12, 5)
        assertEquals(listOf(listOf("Lays"), listOf("Orange candy", "Perk")), rows())
        add("Bingo", PackShape.SARAM, 12, 24, category = "SNACK"); add("Kurkure", PackShape.SARAM, 12, 0, category = "SNACK")
        assertEquals(listOf(listOf("Bingo", "Kurkure", "Lays"), listOf("Orange candy", "Perk")), rows())
        runBlocking { shop.addStock(lays, 24_000) }
        assertEquals("three strips need two places", listOf(listOf("Bingo", "Kurkure"), listOf("Lays"), listOf("Orange candy", "Perk")), rows())
        runBlocking { shop.addStock(lays, 1200_000) }
        assertEquals("never wider than the rod", listOf("Lays"), rows()[1])
    }

    @Test fun `on the rack each one is there once, and opens its page`() {
        add("Lays", PackShape.SARAM, 12, 29, category = "SNACK", size = "₹10", brand = "Lays"); add("Bingo", PackShape.SARAM, 12, null, category = "SNACK", size = "₹10", brand = "Bingo")
        add("Murukku", PackShape.BAG, null, 5, category = "SNACK")
        open(Go.group("SNACK"))
        fun cells(name: String) = phone.onAllNodes(hasContentDescription(name, substring = true)).fetchSemanticsNodes().size
        phone.waitUntil(5_000) { cells("Murukku") == 1 && cells("Lays") == 1 && cells("Bingo") == 1 }
        phone.onNode(hasContentDescription("2 saram", substring = true)).assertExists()
        phone.onNodeWithText("Bingo").performClick(); phone.waitUntil(5_000) { cells("Lays") == 0 && cells("Bingo") == 1 }
        phone.onNode(hasContentDescription("Bingo", substring = true)).performClick(); seen("Count")
    }

    private fun strips() {
        add("Lays potato chips", PackShape.SARAM, 12, 29, 0xBE8A1E, "SNACK", "₹10", "lays", "Lays"); add("Bingo potato chips", PackShape.SARAM, 12, 12, 0xBE8A1E, "SNACK", "₹10", "bingo", "Bingo")
        add("Kurkure masala puffs", PackShape.SARAM, 12, 20, 0xB5642A, "SNACK", "₹10", "kurkure", "Kurkure"); add("Too Yumm potato chips", PackShape.SARAM, 12, 5, 0xBE8A1E, "SNACK", "₹20", "too_yumm", "Too Yumm")
        add("Bingo Mad Angles", PackShape.SARAM, 12, null, 0xB5642A, "SNACK", "₹5", "mad_angles", "Bingo"); add("Groundnut packet", PackShape.SARAM, 12, 9, 0x8A5A34, "SNACK"); add("Popcorn packet", PackShape.SARAM, 12, 0, 0xA8322E, "SNACK")
        add("Murukku", PackShape.BAG, null, 5, category = "SNACK")
    }

    private fun jars() {
        add("Alpenliebe", PackShape.JAR, 100, 263, 0xB0782A, picture = "alpenliebe"); add("Pulse", PackShape.JAR, 100, 120, 0x6E8A2A, picture = "pulse"); add("Mango Bite", PackShape.JAR, 100, 60, 0xC28A1C, picture = "mango_bite")
        add("Orange candy", PackShape.JAR, 100, 80); add("Honey candy", PackShape.JAR, null, null, 0xB8402A); add("Coffee candy", PackShape.JAR, 100, 0, 0x5A3826); add("Boomer", PackShape.JAR, 100, 20, 0xB04A6A, picture = "boomer")
        add("Dairy Milk", PackShape.BOX, 24, 20, 0x4A2F78, picture = "dairy_milk"); add("5 Star", PackShape.BOX, 24, 9, 0xA8821E, picture = "five_star"); add("Gems", PackShape.BOX, 12, 12, 0x8A3A7A)
    }

    private fun rack(name: String, wait: String) {
        open(Go.group(name.substringBefore("-"))); phone.photos(); phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription(wait, substring = true)).fetchSemanticsNodes().isNotEmpty() }
        phone.photos(); phone.shot("rack-$name-${app.prefs.language}")
        phone.onAllNodes(hasScrollToIndexAction()).onLast().performTouchInput { swipeUp() }; phone.photos(); phone.shot("rack-$name-${app.prefs.language}-2")
    }

    @Test fun `sweets that are not wrapped look like themselves, and the owner's photo is a sticker`() {
        add("Groundnut candy", PackShape.JAR, 100, 200, 0x9A5F2C, ta = "கடலை மிட்டாய்"); add("Sesame balls", PackShape.JAR, 100, 100, 0x4A3A34, ta = "எள்ளுருண்டை"); add("Puffed rice balls", PackShape.JAR, 50, 30, 0xB0895A, ta = "பொரி உருண்டை")
        add("Orange candy", PackShape.JAR, 100, 80); add("Kamarkattu", PackShape.JAR, null, null, 0x5A3826)
        val photo = java.io.File(app.cacheDir, "own.jpg").apply {
            val b = android.graphics.Bitmap.createBitmap(600, 800, android.graphics.Bitmap.Config.ARGB_8888)
            android.graphics.Canvas(b).apply { drawColor(0xFFF2EFE6.toInt()); drawCircle(300f, 400f, 190f, android.graphics.Paint().apply { color = 0xFF9A3B1E.toInt() }) }
            outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, it) }
        }
        val nut = all().single { it.product.nameEn == "Groundnut candy" }.product
        runBlocking { shop.saveProduct(nut.copy(photoPath = photo.path), shop.packs(nut.id).first()) }
        rack("SWEET-real", "Groundnut candy")
        open("product/${nut.id}?pack=0"); phone.photos(); phone.shot("jars-item-nut")
    }

    @Test fun `boxes and small ones in pictures`() {
        add("Dairy Milk", PackShape.BOX, 24, 20, 0x4A2F78, picture = "dairy_milk"); add("5 Star", PackShape.BOX, 24, 9, 0xA8821E, picture = "five_star"); add("KitKat", PackShape.BOX, 24, null, 0xA8282A, picture = "kitkat")
        add("Gems", PackShape.BOX, 12, 12, 0x8A3A7A); add("Coconut burfi", PackShape.BOX, 12, 4, 0xB0782A); add("Munch", PackShape.BOX, 12, 0, 0x5A2A78, picture = "munch")
        open(Go.group("SWEET")); phone.waitUntil(5_000) { phone.onAllNodes(hasContentDescription("Gems", substring = true)).fetchSemanticsNodes().isNotEmpty() }
        phone.photos(); phone.shot("rack-boxes-en")
        jars(); strips(); val some = all()
        phone.show { FlowRow { some.forEach { CounterArt(it, Modifier.size(90.dp, 94.dp)) } } }; phone.photos(); phone.shot("rack-small")
    }

    @Test fun `strips in pictures`() { strips(); rack("SNACK", "Lays") }
    @Test fun `jars in pictures`() { jars(); rack("SWEET", "Alpenliebe") }
    @Config(qualifiers = "+ta") @Test fun `strips in Tamil`() { app.prefs.language = "ta"; strips(); add("Banana chips", PackShape.SARAM, 12, 7, 0xC28A1C, "SNACK", "₹10", ta = "நேந்திரம் வாழைக்காய் சிப்ஸ் பாக்கெட்"); rack("SNACK", "Bingo potato") }
    @Config(qualifiers = "+ta") @Test fun `jars in Tamil`() { app.prefs.language = "ta"; jars(); add("Black candy", PackShape.JAR, 100, 215, 0x5A3826, ta = "கருப்பட்டி தேங்காய் மிட்டாய்"); add("Burfi", PackShape.BOX, 12, 7, 0xB0782A, ta = "கடலை பர்ஃபி மிட்டாய்"); rack("SWEET", "Alpenliebe") }
}
