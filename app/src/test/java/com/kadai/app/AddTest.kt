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
        phone.onAllNodes(hasText("Jars and hanging packets")).assertCountEquals(0)
        phone.photos(); phone.shot("front-own-en")
        phone.onNodeWithText("Add items, stock").performClick()
        seen(hasContentDescription("Rice")); seen(hasText("Scan a packet")); seen(hasText("Jars and hanging packets") and hasText("+ Add"))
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

    @Test fun `the jars page leads to candy and chips when the shop has none`() {
        open(Go.COUNTER); seen(hasText("Candy and chocolate")); phone.shot("counter-none")
        phone.onNodeWithText("Lays, chips, Kurkure").performClick()
        seen(hasText("Potato chips") and hasText("Lays, Bingo…")); seen(hasText("Kurkure", substring = true)); phone.photos(); phone.shot("counter-chips")
    }

    @Test fun `an item the shop does not have can be added from the search`() {
        open(Go.ADD)
        phone.onNode(hasSetTextAction()).performTextInput("Amma podi")
        seen(hasText("Add it")); phone.onNodeWithText("Add it").performClick(); phone.waitForIdle()
        assertEquals("Amma podi", nav.currentBackStackEntry?.arguments?.getString("name"))
    }

    @Config(qualifiers = "+ta") @Test fun `in Tamil`() { phone.show { AddContent(listOf(GroupCount("DAL", 14, 0)), "", null, "ta", {}, {}, {}, {}) }; phone.photos(); phone.shot("add-ta") }
}
