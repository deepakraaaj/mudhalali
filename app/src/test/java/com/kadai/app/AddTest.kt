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
import com.kadai.app.feature.setup.setupScreens
import com.kadai.app.feature.shelf.*
import com.kadai.app.ui.Go
import kotlinx.coroutines.runBlocking
import org.junit.After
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
    @After fun close() = app.db.close()

    private fun open(start: String) = phone.show { nav = rememberNavController(); NavHost(nav, start) { shelfScreens(nav); setupScreens(nav); editScreens(nav) } }
    private fun seen(what: SemanticsMatcher) = phone.waitUntil(5_000) { phone.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `the front has only the groups with goods, and one way to add more`() {
        runBlocking { app.shop.saveProduct(Product(nameEn = "Sugar", category = "SUGAR")) }
        open(Go.SHELF)
        seen(hasContentDescription("Sugar, salt, 1"))
        phone.onAllNodes(hasContentDescription("Rice") or hasContentDescription("Millets")).assertCountEquals(0)
        phone.photos(); phone.shot("front-own-en")
        phone.onNodeWithText("Add items, stock").performClick()
        seen(hasContentDescription("Rice")); seen(hasText("Scan a packet"))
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

    @Test fun `an item the shop does not have can be added from the search`() {
        open(Go.ADD)
        phone.onNode(hasSetTextAction()).performTextInput("Amma podi")
        seen(hasText("Add it")); phone.onNodeWithText("Add it").performClick(); phone.waitForIdle()
        assertEquals("Amma podi", nav.currentBackStackEntry?.arguments?.getString("name"))
    }

    @Config(qualifiers = "+ta") @Test fun `in Tamil`() { phone.show { AddContent(listOf(GroupCount("DAL", 14, 0)), "", null, "ta", {}, {}, {}, {}) }; phone.photos(); phone.shot("add-ta") }
}
