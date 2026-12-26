package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertIsNotEnabled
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
    private val ready by lazy { app.readReady() }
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

    @Test fun `every item in the brand list is in the ready list, in its own group`() {
        val names = ready.families.keys.map { ready.all[it].nameEn }.toSet()
        for ((item, chart) in app.readBrands()) { assertTrue(item, item in names); assertEquals(item, chart.group, ready.all[place(item)].aisle.name) }
    }

    @Test fun `every group is laid out in sections, and nothing is left out`() {
        assertEquals(Aisle.entries.toSet(), ready.sections.map { it.aisle }.toSet())
        for (s in ready.sections) for (item in s.items) assertTrue("${s.nameEn}: $item", place(item) >= 0)
        for (aisle in Aisle.entries) {
            val state = PickState(ready.all, aisle = aisle, families = ready.families, hidden = ready.hidden, front = ready.front, sections = ready.sections)
            assertEquals(aisle.name, ready.all.indices.filter { ready.all[it].aisle == aisle && (it !in ready.hidden || it in ready.front) }.toSet(), state.visible.filter { ready.all[it].aisle == aisle }.toSet())
            for ((_, places) in state.shelves) assertEquals(aisle.name, places.distinct(), places)
            assertTrue("$aisle: others ${state.shelves.last()}", state.shelves.none { it.first == null && it.second.size > 6 })
        }
        val soap = PickState(ready.all, aisle = Aisle.BATH, section = "Soap", families = ready.families, hidden = ready.hidden, sections = ready.sections)
        assertEquals(listOf("Bath soap", "Sandal soap", "Turmeric soap", "Washing soap", "Dishwash bar", "Baby soap", "Hand wash"), soap.visible.map { ready.all[it].nameEn })
    }

    @Test fun `Hamam is a bath soap, and every soap stands beside it`() {
        val family = ready.families.getValue(place("Bath soap"))
        assertEquals(setOf("Hamam"), family.rows.single { it.nameEn == "Hamam" }.places.map { ready.all[it].nameEn }.toSet())
        val hamam = ready.all[place("Hamam")].product()
        assertEquals("Bath soap", ready.itemOf(hamam).first)
        assertEquals("Lux", ready.fromBrand(hamam, BrandName("Lux", "லக்ஸ்"), "90 g").nameEn)
        assertEquals("Amma bath soap", ready.fromBrand(hamam, BrandName("Amma", "Amma"), "90 g").nameEn)
        assertEquals("a soap in its box does not hang", PackShape.BOX, ready.all[family.rows[1].places.first { ready.all[it].size == "₹10" }].shape)
        // Red Label is what people ask for, though Brooke Bond makes it.
        val tea = ready.options(listOf(ready.all[place("Red Label")].product().copy(id = 5, pricePaise = 1)), ready.itemOf(ready.all[place("Red Label")].product()).second)
        assertEquals("Red Label", tea.single { it.product != null }.brand); assertTrue(tea.none { it.brand == "Brooke Bond" })
    }

    @Test fun `a brand is offered only for what it makes, in its own sizes`() {
        val semiya = ready.families.getValue(place("Semiya")).rows.single { it.nameEn == "Anil" }
        assertEquals(listOf("180 g", "450 g"), semiya.places.map { ready.all[it].size })
        assertEquals(setOf("Idhayam sesame oil"), ready.all.filter { it.brand == "Idhayam" }.map { it.nameEn }.toSet())
        assertEquals(listOf(""), ready.families.getValue(place("Appalam")).rows.map { it.nameEn })
    }

    @Test fun `a brand's packets are found by typing the brand, not without it`() {
        fun found(text: String) = PickState(ready.all, search = text, families = ready.families, hidden = ready.hidden).run { visible.map { all[it].nameEn } }
        assertTrue("Sakthi sambar powder" in found("sakthi sambar"))
        assertEquals(listOf("Sambar powder", "Sambar powder small packet"), found("sambar powder"))
    }

    private fun pickPage(place: String) = phone.show { val nav = rememberNavController(); NavHost(nav, place) { shelfScreens(nav); setupScreens(nav) } }
    private fun press(vararg keys: String) { for (k in keys) phone.onNode(hasText(k) and hasClickAction()).performClick() }
    private fun one(name: String) = runBlocking { shop() }.filter { it.nameEn == name }

    @Test fun `soap, then bath, then the brand, the price and the weight`() {
        pickPage(Go.pick("BATH"))
        seen("Soap"); seen("Teeth"); phone.photos(); phone.shot("steps-1-group")
        phone.onNode(hasText("Soap") and isSelectable()).performClick()
        seen("Washing soap"); seen("Dishwash bar"); phone.photos(); phone.shot("steps-2-soap")
        tap("Bath soap"); seen("Which brand?"); seen("Hamam"); phone.photos(); phone.shot("steps-3-brand")
        tap("Hamam"); seen("What is the price?"); press("4", "2"); phone.photos(); phone.shot("steps-4-price"); press("Next")
        seen("What weight or size?"); seen("100 g"); phone.photos(); phone.shot("steps-5-weight")
        phone.onNodeWithText("Save").assertIsNotEnabled()
        press("100 g", "Save")
        // On the shelf at once, and the brands are there for the next one.
        seen("₹42"); phone.photos(); phone.shot("steps-6-next")
        assertEquals(listOf(Triple(42_00L, "100 g", "BATH")), one("Hamam").map { Triple(it.pricePaise, it.sizeLabel, it.category) })
        // The same again is a new price, not a second item; ten rupees is a packet by itself.
        phone.onNode(hasText("Hamam") and hasText("₹42")).performClick(); seen("What is the price?"); press("4", "5", "Next"); seen("100 g  (₹42)"); press("100 g  (₹42)", "Save"); seen("₹45")
        phone.onNode(hasText("Hamam") and hasText("₹45")).performClick(); seen("What is the price?"); press("1", "0", "Next"); seen("₹10"); press("Save")
        phone.waitUntil(5_000) { phone.waitForIdle(); one("Hamam").size == 2 }
        assertEquals(setOf(45_00L to "100 g", 10_00L to "₹10"), one("Hamam").map { it.pricePaise to it.sizeLabel }.toSet())
    }

    @Test fun `dal is sold loose and in packets, with a brand of the owner's own`() {
        pickPage(Go.pick("DAL")); seen("Toor dal"); tap("Toor dal"); seen("Udhaiyam"); phone.photos(); phone.shot("steps-dal")
        tap("Loose, others"); seen("What is the price?"); press("1", "6", "0", "Next"); seen("Loose, 1 kg"); phone.photos(); phone.shot("steps-dal-weight"); press("Loose, 1 kg", "Save")
        phone.waitUntil(5_000) { phone.waitForIdle(); one("Toor dal").size == 1 }
        assertEquals(SellUnit.KG to 160_00L, one("Toor dal").single().run { unit to pricePaise })
        seen("₹160"); tap("Other brand"); type("Brand name", "Amma"); press("Next"); seen("What is the price?"); press("8", "5", "Next"); seen("500 g"); press("500 g", "Save")
        phone.waitUntil(5_000) { phone.waitForIdle(); one("Amma toor dal").size == 1 }
        assertEquals(listOf<Any>(SellUnit.PIECE, 85_00L, "500 g", "Amma"), one("Amma toor dal").single().run { listOf(unit, pricePaise, sizeLabel, brand) })
        seen("Amma")
    }

    @Test fun `a biscuit is a brand already, so only its price and weight are asked`() {
        pickPage(Go.pick("BISCUIT")); seen("Parle-G"); tap("Parle-G"); seen("What is the price?"); press("1", "0", "Next")
        seen("What weight or size?"); type("Size", "₹10"); press("Save")
        phone.waitUntil(5_000) { phone.waitForIdle(); one("Parle-G").size == 1 }
        assertEquals("₹10" to "Parle", one("Parle-G").single().run { sizeLabel to brand })
        phone.waitUntil(5_000) { phone.onAllNodesWithText("What weight or size?").fetchSemanticsNodes().isEmpty() }
        seen("You have 1")
    }

    @Test fun `every item in the list can be asked for, in both languages`() = runBlocking {
        // No item leads to a broken name, a second copy of itself, or a size that is nothing.
        val shop = app.shop
        for (aisle in Aisle.entries) {
            val known = shop.otherBrands(app, aisle.name)
            for (i in ready.all.indices.filter { ready.all[it].aisle == aisle && it !in ready.hidden && !ready.all[it].ticked }) {
                val item = ready.all[i].product()
                val (_, names) = ready.itemOf(item)
                val options = ready.options(emptyList(), names)
                for (o in options) assertEquals("${o.art.nameEn} ${o.size}", o.art.nameEn, ready.fromBrand(item, known.named(o.brand), o.size).nameEn)
                val sizes = ready.sizesFor(item, options, "")
                assertEquals(item.nameEn, sizes.distinctBy(::sizeKey), sizes)
            }
        }
    }

    @Config(qualifiers = "+ta") @Test fun `the steps in Tamil on a small phone`() {
        app.prefs.language = "ta"
        val known = runBlocking { app.shop.otherBrands(app, "DAL") }
        val dal = ready.all[place("Toor dal")].product()
        phone.show { StepsContent(dal, known, ready.options(emptyList(), ready.itemOf(dal).second), "ta", {}) { _, _, _, _ -> } }; phone.photos(); phone.shot("steps-x1")
        tap("உதயம்"); press("9", "0"); phone.photos(); phone.shot("steps-x2")
        phone.onAllNodes(hasClickAction()).onLast().performClick(); phone.photos(); phone.shot("steps-x3")
        phone.show { PickScreen(PickState(ready.all, aisle = Aisle.CLEAN, families = ready.families, hidden = ready.hidden, sections = ready.sections), "ta", {}, {}, {}, {}, {}, {}, {}, {}) }; phone.photos(); phone.shot("steps-x4")
        phone.show { PickScreen(PickState(ready.all, aisle = Aisle.SNACK, families = ready.families, hidden = ready.hidden, front = ready.front, sections = ready.sections), "ta", {}, {}, {}, {}, {}, {}, {}, {}) }; phone.photos(); phone.shot("steps-x5")
        phone.show { PickScreen(PickState(ready.all, search = "hamam", families = ready.families, hidden = ready.hidden, sections = ready.sections), "ta", {}, {}, {}, {}, {}, {}, {}, {}) }; phone.photos(); phone.shot("steps-x6")
    }

    @Test fun `the steps, in both languages`() {
        for (lang in listOf("en", "ta")) {
            app.prefs.language = lang
            for ((aisle, item) in listOf("BATH" to "Bath soap", "CLEAN" to "Phenyl", "TEA" to "Tea powder")) {
                val known = runBlocking { app.shop.otherBrands(app, aisle) }
                val product = ready.all[place(item)].product()
                phone.show { StepsContent(product, known, ready.options(emptyList(), ready.itemOf(product).second), lang, {}) { _, _, _, _ -> } }; phone.photos(); phone.shot("steps-${item.substringBefore(' ').lowercase()}-$lang")
            }
            val known = runBlocking { app.shop.otherBrands(app, "BATH") }
            val soap = ready.all[place("Bath soap")].product()
            val hamam = ready.all[place("Hamam")].product().copy(id = 7, sizeLabel = "100 g", pricePaise = 42_00)
            phone.show { StepsContent(soap, known, ready.options(listOf(hamam), ready.itemOf(soap).second), lang, {}) { _, _, _, _ -> } }; phone.photos(); phone.shot("steps-a-$lang")
            tap(if (lang == "ta") "ஹமாம்" else "Hamam"); press("1", "0"); phone.photos(); phone.shot("steps-b-$lang")
            phone.onAllNodes(hasClickAction()).onLast().performClick(); phone.photos(); phone.shot("steps-c-$lang")
            val state = PickState(ready.all, aisle = Aisle.BATH, families = ready.families, hidden = ready.hidden, sections = ready.sections, have = mapOf(place("Bath soap") to 3))
            phone.show { PickScreen(state, lang, {}, {}, {}, {}, {}, {}, {}, {}) }; phone.photos(); phone.shot("steps-page-$lang")
        }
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

    private fun type(label: String, text: String) = phone.onNode(hasSetTextAction() and hasText(label, substring = true)).performTextReplacement(text)
    private fun seen(text: String) = phone.waitUntil(5_000) { phone.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) = phone.onAllNodesWithText(text).onFirst().performScrollTo().performClick()
    private fun page(id: Long) = phone.show { val nav = rememberNavController(); NavHost(nav, Go.product(id)) { shelfScreens(nav) } }

    @Test fun `bajji flour comes in the usual brands, side by side`() {
        page(runBlocking { app.shop.addStarters(listOf(ready.all[place("Bajji bonda flour")])).single() })
        seen("Aachi"); seen("Sakthi"); seen("Other brand"); phone.photos(); phone.shot("brands-bajji")
    }

    @Test fun `any item can get another brand, and the two stand side by side`() {
        val id = runBlocking { app.shop.addStarters(listOf(ready.all[place("Murukku flour")])).single() }
        page(id)
        seen("Another brand or size"); phone.photos(); phone.shot("brands-one"); tap("Another brand or size")
        fun amma(vararg price: String) {
            seen("Which brand?"); phone.onAllNodesWithText("Other brand").onLast().performClick()
            seen("Brand name"); phone.onNodeWithText("Next").assertIsNotEnabled(); type("Brand name", " amma ".let { if (price[0] == "5") "Amma" else it }); phone.onNodeWithText("Next").performClick()
            seen("What is the price?"); press(*price, "Next"); seen("What weight or size?"); phone.onAllNodes(hasText("500 g", substring = true) and hasClickAction() and !hasSetTextAction()).onLast().performClick(); press("Save")
        }
        amma("5", "5")
        seen("Sold ₹55"); seen("Amma"); seen("Loose, others"); phone.photos(); phone.shot("brands-two")
        val new = runBlocking { shop().single { it.brand == "Amma" } }
        assertEquals(listOf("Amma murukku flour", "Amma முறுக்கு மாவு", "500 g", "FLOUR"), listOf(new.nameEn, new.nameTa, new.sizeLabel, new.category))
        // The same again only changes the price of the one that is there.
        tap("Other brand"); amma("6", "0"); seen("Sold ₹60")
        assertEquals(2, runBlocking { shop().size })
    }

    @Test fun `another brand keeps its item, in Tamil, without a size, and from a brand's own page`() = runBlocking {
        val shop = app.shop
        val brands = shop.otherBrands(app, "FLOUR")
        suspend fun add(from: Long, brand: String, size: String): Long {
            val made = ready.fromBrand(app.db.products().get(from)!!, brands.named(brand), size)
            assertNull(shop.sameAs(made, ready)?.product)
            return shop.saveProduct(made)
        }
        suspend fun beside(id: Long) = ready.itemOf(app.db.products().get(id)!!).let { (item, names) -> app.db.shelf().packets(item, names).first().map { it.id }.toSet() }
        val tamil = shop.saveProduct(Product(nameEn = "பஜ்ஜி மாவு", nameTa = "பஜ்ஜி மாவு", category = "FLOUR"))
        val second = add(tamil, "ஆச்சி", ""); val third = add(second, "Velan", "")
        for (id in listOf(tamil, second, third)) assertEquals(setOf(tamil, second, third), beside(id))
        assertEquals("Velan பஜ்ஜி மாவு" to "Aachi", app.db.products().get(third)!!.nameEn to app.db.products().get(second)!!.brand)
        val sambar = shop.addStarters(listOf(ready.all[place("Sakthi sambar powder")])).single()
        assertEquals("MTR sambar powder", ready.fromBrand(app.db.products().get(sambar)!!, BrandName("MTR", "எம்.டி.ஆர்"), "100 g").nameEn)
        assertEquals("a brand the ready list knows", "mtr", shop.sameAs(ready.fromBrand(app.db.products().get(sambar)!!, BrandName("MTR", "எம்.டி.ஆர்"), "100g"), ready)!!.starter!!.brand.lowercase())
        assertEquals(10_00L, ready.fromBrand(app.db.products().get(sambar)!!, BrandName("Amma", "Amma"), "10 rs").pricePaise)
    }

    private suspend fun shop() = app.shop.find("", 100)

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
