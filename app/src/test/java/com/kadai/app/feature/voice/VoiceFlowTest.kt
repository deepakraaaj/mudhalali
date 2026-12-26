package com.kadai.app.feature.voice

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.rememberNavController
import com.kadai.app.KadaiApp
import com.kadai.app.SMALL_PHONE
import com.kadai.app.data.PartyKind
import com.kadai.app.data.Product
import com.kadai.app.kadai
import com.kadai.app.show
import com.kadai.app.ui.Go
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The real screen on a phone that has no voice typing: it still opens, and typing does everything. */
@RunWith(RobolectricTestRunner::class)
@Config(qualifiers = "en-$SMALL_PHONE", application = KadaiApp::class)
class VoiceFlowTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    private fun see(text: String) = phone.waitUntil(10_000) { phone.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty() }

    @Test fun `typed credit to someone new, corrected, then saved`() {
        val app = phone.activity.kadai
        app.prefs.language = "en"
        runBlocking { app.shop.saveProduct(Product(nameEn = "Milk", pricePaise = 2800)) }
        phone.show { val nav = rememberNavController(); NavHost(nav, Go.VOICE) { voiceScreens(nav) } }
        phone.waitForIdle()
        assertNotNull("listens as soon as it opens", shadowOf(phone.activity).nextStartedActivityForResult)

        phone.onNode(hasSetTextAction()).performTextInput("kumar 2 milk credit")
        phone.onNodeWithContentDescription("OK").performClick()
        see("Add Kumar"); phone.onNodeWithText("Add Kumar").performClick()
        see("Write credit ₹56"); phone.onNodeWithText("₹56").performClick()
        see("How many rupees?")
        phone.onNodeWithText("6").performClick(); phone.onNodeWithText("0").performClick(); phone.onNodeWithText("OK").performClick()
        see("Write credit ₹60")
        assertEquals("nothing saved before the button", 0, runBlocking { app.shop.people(PartyKind.CUSTOMER).first().size })
        phone.onNodeWithText("Write credit ₹60").performClick()
        see("Tap and speak")
        assertEquals(listOf("Kumar" to 6000L), runBlocking { app.shop.people(PartyKind.CUSTOMER).first().map { it.name to it.balancePaise } })
    }
}
