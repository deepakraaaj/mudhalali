package com.kadai.app.feature.bill

import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kadai.app.KadaiApp
import com.kadai.app.SMALL_PHONE
import com.kadai.app.data.*
import com.kadai.app.kadai
import com.kadai.app.show
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The whole review, tapped through as the owner would, on the real screen. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class BillFlowTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    /** Work comes back from other threads to a paused main thread, so let it run while waiting. */
    private fun until(what: String, ready: () -> Boolean) {
        repeat(300) { shadowOf(Looper.getMainLooper()).idle(); phone.waitForIdle(); if (ready()) return; Thread.sleep(20) }
        fail("Never happened: $what")
    }
    private fun sees(text: String) = until("sees $text") { phone.onAllNodesWithText(text, substring = true).fetchSemanticsNodes().isNotEmpty() }
    private fun tap(text: String) { sees(text); phone.onAllNodesWithText(text, substring = true).onFirst().performScrollToOrStay().performClick(); phone.waitForIdle() }
    private fun SemanticsNodeInteraction.performScrollToOrStay() = also { try { it.performScrollTo() } catch (_: AssertionError) { } }

    @Test fun `by hand from the first item to stock, with back and the expiry list`() {
        val app = phone.activity.kadai
        val id = runBlocking {
            app.shop.saveProduct(Product(nameEn = "Clinic Plus", pricePaise = 200, costPaise = 180), listOf(Pack(0, 0, PackKind.SARAM, 16_000), Pack(0, 0, PackKind.BOX, 320_000)))
        }
        val desk = BillDesk.of(app)
        until("loaded") { desk.drafts.value != null }
        val bill = desk.start(emptyList())
        var left = false
        var expiry = 0L
        phone.show { BillReviewScreen(bill, { left = true }, { left = true }, { expiry = it }) }

        tap("Check now")
        sees("What came?")
        phone.onNode(hasSetTextAction()).performTextInput("clin")
        tap("Clinic Plus")
        sees("How many came?")
        phone.activity.runOnUiThread { phone.activity.onBackPressedDispatcher.onBackPressed() }
        sees("What came?")
        phone.onNode(hasSetTextAction()).performTextInput("clin")
        tap("Clinic Plus")
        sees("How many came?"); tap("3"); tap("Correct")
        tap("3 saram")
        sees("How much on the bill?"); tap("9"); tap("6"); tap("Correct")
        // ₹96 for 48 is ₹2 each, up from ₹1.80.
        sees("The buying cost went up"); tap("Keep")
        sees("1 fine"); tap("Next")
        phone.onNode(hasSetTextAction()).performTextInput("Ravi Agency")
        tap("Cash"); tap("Add to stock")
        sees("Added to stock"); assertFalse(left)
        tap("Clinic Plus"); assertTrue(expiry > 0)
        runBlocking {
            assertEquals(48_000L, app.shop.product(id).first()!!.stockMilli); assertEquals(200L, app.shop.product(id).first()!!.costPaise)
            app.shop.setExpiry(expiry, app.shop.today() + 100)
        }
        until("date gone") { phone.onAllNodesWithText("Clinic Plus").fetchSemanticsNodes().isEmpty() }
        tap("Done"); assertTrue(left)
    }
}
