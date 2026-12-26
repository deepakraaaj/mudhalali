package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.feature.setup.*
import com.kadai.app.feature.update.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = KadaiApp::class)
class UpdateTest {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<KadaiApp>()

    @Test fun `only a higher number is newer`() {
        assertTrue(isNewer("1.10.0", "1.9.9")); assertTrue(isNewer("1.1", "1.0.9")); assertTrue(isNewer("2", "1.9"))
        assertFalse(isNewer("1.1.0", "1.1.0")); assertFalse(isNewer("1.1", "1.1.0")); assertFalse(isNewer("1.0.9", "1.1.0"))
        assertFalse(isNewer("beta", "1.0")); assertFalse(isNewer("", "1.0")); assertFalse(isNewer("1.x", "1.0"))
    }

    @Test fun `the version comes from where the latest page leads`() {
        assertEquals("1.1.0", versionIn("https://github.com/a/b/releases/tag/v1.1.0"))
        assertNull(versionIn("https://github.com/a/b/releases")); assertNull(versionIn(null)); assertNull(versionIn("https://github.com/login?to=/tag/v1/x"))
    }

    @Test fun `every version says what it brings, in both languages`() {
        val json = app.assets.open("whats-new.json").bufferedReader().readText()
        assertEquals("whats-new.json is for this version", BuildConfig.VERSION_NAME, JSONObject(json).getString("version"))
        assertTrue(app.newsHere("en").size in 1..6); assertEquals(app.newsHere("en").size, app.newsHere("ta").size)
        assertEquals(emptyList<String>(), readNews("<html>", "ta")); assertEquals(emptyList<String>(), readNews("{}", "ta"))
    }

    @Test fun `the card and the page`() {
        val state = UpdateState("1.2.0", app.newsHere("en"))
        var tapped = 0
        phone.show { Column { UpdateCard(state) { tapped++ }; UpdatePage(state) { tapped++ } } }
        phone.onNodeWithText("Update now").performClick(); assertEquals(1, tapped); phone.photos(); phone.shot("update-ready")
        phone.show { Column { UpdateCard(state.copy(percent = 42)) {}; UpdatePage(state.copy(percent = 42)) {} } }
        phone.photos(); phone.shot("update-getting")
        phone.show { UpdatePage(state.copy(percent = 42)) {} }; phone.onNodeWithText("Downloading 42%").assertIsNotEnabled()
        phone.show { UpdatePage(state.copy(trouble = Trouble.DOWNLOAD)) {} }; phone.onNodeWithText("Could not download", substring = true).assertExists()
        phone.show { SettingsScreen(SettingsState(language = "en"), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }; phone.photos(); phone.shot("update-settings")
    }

    @Config(qualifiers = "+ta") @Test fun `in Tamil`() { phone.show { NewsPage(app.newsHere("ta")) {} }; phone.photos(); phone.shot("update-news-ta") }
}
