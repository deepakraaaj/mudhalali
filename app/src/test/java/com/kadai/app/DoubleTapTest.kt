package com.kadai.app

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.Product
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Two quick taps, the second one before the next screen has arrived. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = SMALL_PHONE)
class DoubleTapTest {
    @get:Rule val phone = createEmptyComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Context>().kadai
    private lateinit var scenario: ActivityScenario<MainActivity>

    @Before fun open() {
        app.prefs.language = "en"; app.prefs.setupDone = true
        runBlocking { app.shop.saveProduct(Product(nameEn = "Soap", pricePaise = 4000, category = "RICE")) }
        scenario = ActivityScenario.launch(MainActivity::class.java)
    }
    @After fun close() { scenario.close(); app.db.close() }

    private fun shelf() = hasContentDescription("Soap", substring = true)
    private fun see(what: SemanticsMatcher) = phone.waitUntil(10_000) { phone.onAllNodes(what).fetchSemanticsNodes().isNotEmpty() }
    private fun gone(what: SemanticsMatcher) = phone.waitUntil(10_000) { phone.onAllNodes(what).fetchSemanticsNodes().isEmpty() }
    /** 60 ms between the taps, so the screen that is leaving is still there for the second. */
    private fun tapTwice(what: SemanticsMatcher) {
        see(what); phone.waitForIdle()
        phone.mainClock.autoAdvance = false
        val at = phone.onNode(what).fetchSemanticsNode().boundsInRoot.center
        repeat(2) { phone.onAllNodes(isRoot()).onFirst().performTouchInput { down(at); up() }; phone.mainClock.advanceTimeBy(60) }
        phone.mainClock.autoAdvance = true
        phone.waitForIdle()
    }

    @Test fun `back twice does not empty the app, an item twice opens it once`() {
        see(hasContentDescription("Rice, 1")); phone.onNode(hasContentDescription("Rice, 1")).performClick()
        tapTwice(shelf()); see(hasText("Count"))
        scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
        see(shelf()); gone(hasText("Count"))

        phone.onNode(shelf()).performClick(); see(hasText("Count"))
        tapTwice(hasContentDescription("Back")); see(shelf())
    }
}
