package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.setup.*
import com.kadai.app.feature.shelf.*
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
import org.robolectric.annotation.GraphicsMode

/** One item in its sizes, each size in many brands. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class BrandsTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<KadaiApp>()
    private val plain by lazy { app.readStarter() }
    private val ready by lazy { withBrands(plain, app.readBrands()) }
    private fun place(name: String) = ready.all.indexOfFirst { it.nameEn == name }

    @Before fun english() { app.prefs.language = "en" }

    @Test fun `plain items keep their place and nothing is in the list twice`() {
        assertEquals(plain, ready.all.take(plain.size))
        assertEquals(emptySet<Any>(), ready.all.groupBy { it.nameEn.lowercase() to it.size }.filterValues { it.size > 1 }.keys)
        assertEquals(emptySet<Any>(), ready.all.groupBy { it.nameTa to it.size }.filterValues { it.size > 1 }.keys)
    }

    @Test fun `sambar powder comes in every brand and size, with the ready Aachi packet among them`() {
        val family = ready.families.getValue(place("Sambar powder"))
        assertEquals(listOf("", "Aachi", "Sakthi", "MTR", "Everest", "Annapoorna"), family.rows.map { it.nameEn })
        assertEquals(listOf("₹5", "₹10", "50 g", "100 g", "200 g", "500 g"), family.rows[1].places.map { ready.all[it].size })
        assertTrue(place("Aachi sambar powder") < plain.size)
        assertTrue(family.rows[1].places.all { ready.all[it].picture == "aachi_sambar" && ready.all[it].brand == "Aachi" })
    }

    @Test fun `aashirvaad atta is not offered again as wheat flour`() {
        val row = ready.families.getValue(place("Wheat flour")).rows.single { it.nameEn == "Aashirvaad" }
        assertEquals(setOf("Aashirvaad atta"), row.places.map { ready.all[it].nameEn }.toSet())
        assertEquals(listOf("500 g", "1 kg", "2 kg", "5 kg", "10 kg"), row.places.map { ready.all[it].size })
    }

    @Test fun `every item in the brand list is in the ready list`() =
        assertEquals(app.readBrands().keys, ready.families.keys.map { ready.all[it].nameEn }.toSet())

    @Test fun `a brand is offered only for what it makes, in its own sizes`() {
        val semiya = ready.families.getValue(place("Semiya")).rows.single { it.nameEn == "Anil" }
        assertEquals(listOf("180 g", "450 g"), semiya.places.map { ready.all[it].size })
        assertEquals(setOf("Idhayam sesame oil"), ready.all.filter { it.brand == "Idhayam" }.map { it.nameEn }.toSet())
        assertFalse(place("Appalam") in ready.families)
    }

    @Test fun `a brand's packets are found by typing the brand, not without it`() {
        fun found(text: String) = PickState(ready.all, search = text, families = ready.families, hidden = ready.hidden).run { visible.map { all[it].nameEn } }
        assertTrue("Sakthi sambar powder" in found("sakthi sambar"))
        assertEquals(listOf("Sambar powder", "Sambar powder small packet"), found("sambar powder"))
    }

    @Test fun `the sheet`() {
        for (lang in listOf("en", "ta")) {
            val family = ready.families.getValue(place("Sambar powder"))
            val state = PickState(ready.all, setOf(family.rows[2].places[3], family.rows[2].places[1]), setOf(family.rows[1].places[3]), prices = mapOf(family.rows[1].places[3] to 60_00), aisle = Aisle.MASALA, families = ready.families, hidden = ready.hidden)
            phone.show { FamilySheet(state, family, lang, {}, {}, {}) }; phone.shot("brands-sheet-$lang")
            phone.show { PickScreen(state, lang, {}, {}, {}, {}, {}, {}, {}, {}) }; phone.shot("brands-pick-$lang")
        }
    }

    @Test fun `in the sheet a size opens the brands that come in it, with the shop's price`() {
        val family = ready.families.getValue(place("Sambar powder"))
        val have = family.rows[1].places[3]
        var picked = -1
        phone.show { FamilySheet(PickState(ready.all, onShelf = setOf(have), prices = mapOf(have to 60_00)), family, "en", { picked = it }, {}, {}) }
        phone.onNodeWithText("₹60", substring = true).assertExists()
        phone.onNodeWithText("50 g").performClick()
        phone.onAllNodesWithText("MTR").assertCountEquals(0)
        phone.onNodeWithText("Sakthi").performClick()
        assertEquals("Sakthi sambar powder" to "50 g", ready.all[picked].run { nameEn to size })
    }

    @Test fun `the item page shows the sizes, then every brand in that size with its price`() {
        val rows = ready.families.getValue(place("Sambar powder")).rows
        val ids = runBlocking {
            val shop = app.shop
            val ids = shop.addStarters((rows[1].places.drop(2).take(3) + rows[2].places.drop(2).take(2) + rows[1].places[1]).map { ready.all[it] })
            listOf(32_00L, 60_00L, 115_00L, 30_00L, 58_00L).forEachIndexed { i, price -> shop.setPrice(ids[i], price) }
            // A brand that is not in the list belongs here too.
            ids + shop.saveProduct(Product(nameEn = "Amma sambar powder", brand = "Amma", sizeLabel = "100g", pricePaise = 45_00, category = "MASALA"))
        }
        phone.show { val nav = rememberNavController(); NavHost(nav, Go.product(ids[0])) { shelfScreens(nav) } }
        fun seen(text: String) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        fun card(brand: String, under: String) = hasText(brand) and hasText(under)
        fun shown(brand: String, under: String) = phone.waitUntil(5_000) { phone.onAllNodes(card(brand, under)).fetchSemanticsNodes().isNotEmpty() }
        seen("₹10"); shown("Aachi", "₹32"); shown("Sakthi", "₹30"); shown("Annapoorna", "+ Add"); seen("Sold ₹32")
        phone.onAllNodes(card("Amma", "₹45")).assertCountEquals(0)
        phone.onNodeWithText("100 g").performClick(); seen("Sold ₹60"); shown("Aachi", "₹60"); shown("Sakthi", "₹58"); shown("Amma", "₹45")
        phone.photos(); phone.shot("brands-sizes")
        // Every size carries this brand's own price, and a new price is one tap on the old one.
        shown("50 g", "₹32"); shown("200 g", "₹115")
        phone.onNodeWithContentDescription("Change the price").performClick(); seen("What is the price of 100 g?")
        phone.onNodeWithText("6").performClick(); phone.onNodeWithText("4").performClick(); phone.onNodeWithText("Save").performClick()
        seen("Sold ₹64"); shown("100 g", "₹64"); shown("Aachi", "₹64"); shown("200 g", "₹115")
        phone.onNode(card("Sakthi", "₹58")).performClick(); seen("Sold ₹58"); shown("50 g", "₹30"); shown("200 g", "₹115")
        phone.onNode(card("200 g", "₹115")).performClick(); seen("Sold ₹115")
    }

    private fun card(title: String, under: String) = hasText(title) and hasText(under)

    @Test fun `loose oil the shop already has still leads to every size and brand, and one tap adds a packet`() {
        val loose = runBlocking { app.shop.saveProduct(Product(nameEn = "Sunflower oil", nameTa = "சூரியகாந்தி எண்ணெய்", unit = SellUnit.LITRE, shape = PackShape.TIN, pricePaise = 105_00, category = "OIL", picture = "gold_winner")) }
        phone.show { val nav = rememberNavController(); NavHost(nav, Go.product(loose)) { shelfScreens(nav) } }
        fun seen(text: String) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        seen("Loose"); seen("500 ml"); seen("5 litre")
        phone.photos(); phone.shot("brands-loose")
        phone.onAllNodesWithText("1 litre").onFirst().performClick(); seen("Gold Winner"); seen("Sundrop"); seen("Fortune")
        phone.onAllNodesWithText("Sold ₹105").assertCountEquals(0)
        phone.photos(); phone.shot("brands-oil")
        phone.onNodeWithText("Gold Winner").performClick(); seen("Save")
        for (n in listOf("9", "8")) phone.onNodeWithText(n).performClick()
        phone.onNodeWithText("Save").performClick()
        seen("Sold ₹98")
        phone.photos(); phone.shot("brands-oil-added")
        // Back to the loose one: the whole page changes with the size.
        phone.onNode(card("Loose", "₹105")).performClick(); seen("Sold ₹105")
    }

    @Test fun `an item typed in Tamil has the same brands, and adding one it has uses it`() {
        val shop = app.shop
        val oil = ready.all.first { it.nameEn == "Gold Winner sunflower oil" && it.size == "1 litre" }
        val id = runBlocking { shop.saveProduct(Product(nameEn = oil.nameTa, nameTa = oil.nameTa, sizeLabel = "1 litre", pricePaise = 90_00, category = "OIL")) }
        val mine = runBlocking { app.db.products().get(id)!! }
        assertEquals("Sunflower oil", ready.itemOf(mine).first)
        assertEquals(listOf(id), runBlocking { shop.db.shelf().packets("Sunflower oil", ready.itemOf(mine).second).first() }.map { it.id })
        assertEquals(id, runBlocking { shop.setDaily(Daily(oil.product(), oil), 98_00) })
        assertEquals(98_00L, runBlocking { app.db.products().get(id)!!.pricePaise })
    }

    @Test fun `an old plain Lay's still leads to the packets`() =
        assertEquals("Potato chips", ready.itemOf(Product(nameEn = "Lay's", nameTa = "லேஸ்", brand = "Lay's")).first)

    @Test fun `oil is sold in packets only, and chips by brand and price`() {
        assertTrue(plain.filter { it.aisle == Aisle.OIL }.all { it.unit == SellUnit.PIECE && it.size.isNotEmpty() })
        val chips = ready.families.values.single { ready.all[it.members[0]].nameEn == "Potato chips" }
        assertEquals(listOf("", "Lays", "Bingo", "Too Yumm"), chips.rows.map { it.nameEn })
        assertTrue(chips.members.all { ready.all[it].run { shape == PackShape.SARAM && packs == listOf(PackKind.SARAM to 12_000L) && rupees > 0 } })
    }

    @Test fun `a ten rupee packet comes with its price, in a strip, and is found by asking for it`() {
        val item = ready.all[ready.families.getValue(place("Sambar powder")).rows[2].places[1]]
        assertEquals("Sakthi sambar powder" to "₹10", item.nameEn to item.size)
        val id = runBlocking { app.shop.addStarters(listOf(item)).single() }
        val product = runBlocking { app.db.products().get(id)!! }
        assertEquals(10_00L to PackShape.SARAM, product.pricePaise to product.shape)
        for (asked in listOf("sakthi 10rs", "sambar 10 rs", "sakthi ₹10", "Rs. 10 sambar", "10 ரூபாய் சாம்பார்")) {
            assertEquals(asked, listOf(id), runBlocking { app.shop.find(asked) }.map { it.id })
            assertTrue(asked, item.matches(asked))
        }
        assertEquals("ordinary words stay", "10 rusk 100 g", com.kadai.app.domain.rupeeSize("10 rusk 100 g"))
    }

    @Test fun `aashirvaad atta stands beside the other wheat flours`() {
        val (item, names) = ready.itemOf(ready.all[place("Aashirvaad atta")].product())
        assertEquals("Wheat flour", item); assertTrue("Naga wheat flour" in names)
        assertEquals("Sambar powder", ready.itemOf(ready.all[place("Sakthi sambar powder")].product()).first)
        assertEquals("cooker", ready.itemOf(Product(nameEn = "Prestige cooker", brand = "Prestige")).first)
    }
}
