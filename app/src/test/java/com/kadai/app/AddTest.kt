package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.feature.edit.editScreens
import com.kadai.app.feature.setup.*
import com.kadai.app.feature.shelf.*
import com.kadai.app.ui.Go
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The front shows only what the shop has. Everything else waits on the page where goods come in. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class AddTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<KadaiApp>()
    private lateinit var nav: NavHostController

    @Before fun english() { app.prefs.language = "en" }

    private fun open(start: String) = phone.show { nav = rememberNavController(); NavHost(nav, start) { shelfScreens(nav); setupScreens(nav); editScreens(nav) } }
    private fun seen(what: SemanticsMatcher) = phone.waitUntil(5_000) { phone.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `the front has only the groups with goods, and one way to add more`() {
        runBlocking { app.shop.saveProduct(Product(nameEn = "Sugar", category = "SUGAR")) }
        open(Go.SHELF)
        seen(hasContentDescription("Sugar, salt, 1"))
        phone.onAllNodes(hasContentDescription("Rice") or hasContentDescription("Millets")).assertCountEquals(0)
        phone.photos(); phone.shot("front-own-en")
        phone.onNodeWithText("Add items, stock").performClick()
        seen(hasContentDescription("Rice")); seen(hasText("Scan a packet"));
        phone.photos(); phone.shot("add-en")
        phone.onNodeWithContentDescription("Rice").performClick()
        phone.waitForIdle(); assertEquals(Go.PICK, nav.currentDestination?.route)
    }

    @Test fun `searching your own item leads to its stock`() {
        val id = runBlocking { app.shop.saveProduct(Product(nameEn = "Sugar", sizeLabel = "1 kg", category = "SUGAR")) }
        open(Go.ADD)
        phone.onNode(hasSetTextAction()).performTextInput("sug")
        seen(hasText("Sugar  1 kg")); phone.shot("add-found-en")
        phone.onNodeWithText("Sugar  1 kg").performClick()
        seen(hasText("How many came in?")); phone.shot("add-stock-en")
        phone.onNodeWithText("7").performClick(); phone.onNodeWithText("Next").performClick()
        seen(hasText("Add without a date")); phone.onNodeWithText("Add without a date").performClick()
        // Back on the same page, ready for the next item.
        seen(hasText("Items and stock"))
        assertEquals(7_000L, runBlocking { app.db.products().get(id)!!.stockMilli })
    }

    @Test fun `typing can finds candy in the ready list, from both searches`() {
        open(Go.SHELF)
        phone.onNode(hasSetTextAction()).performTextInput("can")
        seen(hasText("Add it")); phone.onNodeWithText("Add it").performClick()
        seen(hasText("Orange candy")); phone.photos(); phone.shot("add-candy")
        phone.onNodeWithText("Orange candy").performClick()
        seen(hasText("Orange candy") and isToggleable()); phone.photos(); phone.shot("add-candy-pick")
        phone.onNode(hasText("Orange candy") and isToggleable()).performClick()
        seen(hasText("Put on shelf (1)")); phone.onNodeWithText("Put on shelf (1)").performClick()
        phone.waitUntil(5_000) { runBlocking { app.shop.find("orange candy") }.size == 1 }
    }

    @Test fun `candy, chocolate and chips find the brands too`() {
        val ready = withBrands(app.readStarter(), app.readBrands())
        fun found(text: String) = ready.find(text, emptyMap()).map { it.nameEn }
        assertTrue(found("candy").containsAll(listOf("Orange candy", "Eclairs", "Pulse"))); assertEquals("candy", found("candy").first().substringAfterLast(' '))
        assertTrue("Dairy Milk" in found("choco")); assertTrue(found("மிட்டாய்").size > 10)
        assertTrue(found("chips").containsAll(listOf("Potato chips", "Masala puffs"))); assertTrue("Lays potato chips" in found("lays")); assertTrue("Kurkure masala puffs" in found("kurkure"))
    }

    @Test fun `a group the shop has opens its own items, and an owned item in the ready list opens its page`() {
        runBlocking { app.shop.addStarters(app.readStarter().filter { it.nameEn == "Orange candy" }) }
        open(Go.ADD)
        seen(hasScrollToIndexAction()); phone.onAllNodes(hasScrollToIndexAction()).onFirst().performScrollToNode(hasContentDescription("Sweets", substring = true))
        phone.onNode(hasContentDescription("Sweets", substring = true)).performClick()
        seen(hasContentDescription("Orange candy", substring = true)); phone.onNodeWithText("More items").assertDoesNotExist()
        phone.onNode(hasContentDescription("More items")).performClick()
        seen(hasText("Toffee")); phone.onNode(hasText("Toffee") and isSelectable()).performClick()
        seen(hasText("Orange candy") and hasText("On your shelf")); phone.photos(); phone.shot("pick-sweets")
        phone.onNode(hasText("Orange candy")).performClick(); phone.waitForIdle()
        assertEquals(Go.PRODUCT, nav.currentDestination?.route)
    }

    @Test fun `after ticking, prices and then how many are asked`() {
        open(Go.pick("SWEET", "Orange candy")); seen(hasText("Orange candy") and isToggleable()); phone.onNode(hasText("Orange candy") and isToggleable()).performClick()
        seen(hasText("Put on shelf (1)")); phone.onNodeWithText("Put on shelf (1)").performClick()
        seen(hasText("Fill prices")); phone.onNodeWithText("Fill prices").performClick()
        seen(hasText("1") and hasClickAction()); phone.onNode(hasText("1") and hasClickAction()).performClick(); phone.onNodeWithText("Next").performClick()
        seen(hasText("Done")); phone.onNodeWithText("Done").performClick()
        seen(hasText("How many are in one full jar?")); phone.onNodeWithText("100").performClick()
        seen(hasText("0 jar")); phone.onNodeWithText("2").performClick(); phone.photos(); phone.shot("count-new-jar")
        phone.onNodeWithText("2 jar").let { _ -> phone.onAllNodes(hasText("2 jar") and hasClickAction()).onLast().performClick() }
        seen(hasText("Save")); phone.onNodeWithText("Save").performClick()
        phone.waitUntil(5_000) { runBlocking { app.shop.find("orange candy").single().stockMilli } == 200_000L }
    }

    @Test fun `Lays and Kurkure stand by name among the chips`() {
        open(Go.pick(search = "chips")); seen(hasText("Lays potato chips")); seen(hasText("Kurkure masala puffs")); phone.photos(); phone.shot("pick-chips")
        val ready = withBrands(app.readStarter(), app.readBrands())
        fun found(text: String, shelf: Map<String, Long> = emptyMap()) = ready.find(text, shelf).map { it.nameEn }
        for (typed in listOf("லேஸ்", "Lay's", "lays")) assertTrue(typed, "Lays potato chips" in found(typed))
        assertTrue("Kurkure masala puffs" in found("குர்குரே"))
        val plain = ready.all.first { it.nameEn == "Chilli powder" && it.size.isNotEmpty() }
        assertTrue("other brands are still offered", "Chilli powder" in found("chilli powder", listOf(ShelfName(plain.nameEn, plain.nameTa, plain.size)).shelfPrices()))
    }

    @Test fun `an item the shop does not have can be added from the search`() {
        open(Go.ADD)
        phone.onNode(hasSetTextAction()).performTextInput("Amma podi")
        seen(hasText("Add it")); phone.onNodeWithText("Add it").performClick(); phone.waitForIdle()
        assertEquals("Amma podi", nav.currentBackStackEntry?.arguments?.getString("name"))
    }

    @Config(qualifiers = "+ta") @Test fun `in Tamil`() { phone.show { AddContent(listOf(GroupCount("DAL", 14, 0)), "", null, "ta", {}, {}, {}, {}) }; phone.photos(); phone.shot("add-ta") }
}
