package com.kadai.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The whole app, from the first screen to items on the shelf. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE)
class WelcomeFlowTest {
    @get:Rule val phone = createAndroidComposeRule<MainActivity>()
    private fun text(id: Int, vararg args: Any) = phone.activity.getString(id, *args)
    private fun tap(text: String) { phone.onNodeWithText(text).performClick(); phone.waitForIdle() }

    @Test fun `welcome leads to the ready list, then to prices, and never comes back`() {
        val app = phone.activity.kadai
        assertEquals("Next in Tamil", "அடுத்து", text(R.string.setup_next))
        tap("English"); assertEquals("en", app.prefs.language)
        phone.waitUntil(5000) { phone.activity.getString(R.string.setup_next) == "Next" }
        tap("Next"); tap("Later"); tap(text(R.string.setup_fill_list))
        assertTrue(app.prefs.setupDone)
        phone.waitUntil(15000) { runCatching { phone.onNodeWithText(text(R.string.setup_take_all, 23)).assertExists() }.isSuccess }
        // One kind of rice, all of it at once.
        phone.onNode(androidx.compose.ui.test.hasText("Raw rice") and androidx.compose.ui.test.isSelectable()).performClick()
        phone.waitUntil(5000) { runCatching { phone.onNodeWithText(text(R.string.setup_take_all, 3)).assertExists() }.isSuccess }
        tap(text(R.string.setup_take_all, 3))
        phone.waitUntil(5000) { runCatching { phone.onNodeWithText(text(R.string.setup_put, 3)).assertExists() }.isSuccess }
        tap(text(R.string.setup_put, 3))
        phone.waitUntil(5000) { runCatching { phone.onNodeWithText(text(R.string.setup_price_now)).assertExists() }.isSuccess }
        tap(text(R.string.setup_price_now))
        phone.waitUntil(5000) { runCatching { phone.onNodeWithText("Ponni raw rice").assertExists() }.isSuccess }
        tap("5"); tap("8"); tap("Next")
        phone.waitUntil(5000) { kotlinx.coroutines.runBlocking { app.db.setup().unpriced().size } == 2 }
        assertEquals("Ponni raw rice", kotlinx.coroutines.runBlocking { app.shop.find("ponni raw") }.single { it.pricePaise == 5800L }.nameEn)
        // Leaving the prices leads on to how many there are, and leaving that to the shelf.
        phone.runOnUiThread { phone.activity.onBackPressedDispatcher.onBackPressed() }; phone.waitForIdle()
        phone.waitUntil(5000) { runCatching { phone.onNodeWithText(text(R.string.edit_count_q)).assertExists() }.isSuccess }
        phone.runOnUiThread { phone.activity.onBackPressedDispatcher.onBackPressed() }; phone.waitForIdle()
        assertTrue("on the shelf, not finished", !phone.activity.isFinishing)
        phone.runOnUiThread { phone.activity.onBackPressedDispatcher.onBackPressed() }; phone.waitForIdle()
        assertTrue("nothing behind the shelf", phone.activity.isFinishing)
    }
}
