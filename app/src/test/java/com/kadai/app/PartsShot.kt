package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.kadai.app.data.PackShape
import com.kadai.app.ui.BigButton
import com.kadai.app.ui.Choice
import com.kadai.app.ui.Ink
import com.kadai.app.ui.KeyPad
import com.kadai.app.ui.PackArt
import com.kadai.app.ui.PackSign
import com.kadai.app.ui.PriceTag
import com.kadai.app.ui.ShelfEdge
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = android.app.Application::class)
class PartsShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    @Test fun parts() {
        val items = listOf(
            Triple(PackShape.SARAM, "ஷாம்பு" to "", 0x6A4C93), Triple(PackShape.SACK, "பொன்னி அரிசி" to "", 0x8A6D3B),
            Triple(PackShape.TIN, "Sunflower oil" to "15 litre", 0xC48A12), Triple(PackShape.TRAY, "Egg" to "", 0x8E8A83),
            Triple(PackShape.BAG, "Toor dal" to "500 g", 0xC98A1B), Triple(PackShape.BOX, "Tea" to "250 g", 0x7A2E1D),
            Triple(PackShape.JAR, "Ghee" to "200 ml", 0xC7921A), Triple(PackShape.BOTTLE, "Sesame oil" to "1 litre", 0x8C5A14),
        )
        phone.show {
            Column {
                for (row in items.chunked(4)) {
                    Row(Modifier.background(Ink.wallBrush).padding(horizontal = 6.dp), Arrangement.spacedBy(4.dp), Alignment.Bottom) {
                        for ((shape, name, color) in row) PackSign(shape, Modifier.weight(1f).size(84.dp))
                    }
                    Box { ShelfEdge(); Row(Modifier.offset(y = (-3).dp)) { for (i in row.indices) Box(Modifier.weight(1f), Alignment.Center) { PriceTag(100L * (i * 45 + 1)) } } }
                }
                Row(Modifier.padding(12.dp), Arrangement.spacedBy(8.dp)) {
                    Choice("எல்லாம்", true, {}); Choice("முதலில் விற்க", false, {}, dot = Ink.amber)
                }
                KeyPad("12", {}, Modifier.padding(horizontal = 12.dp))
                BigButton("விற்றது · ₹15", {}, Modifier.padding(12.dp))
            }
        }
        phone.shot("parts")
    }

    @Test fun said() {
        val host = androidx.compose.material3.SnackbarHostState()
        phone.show {
            androidx.compose.runtime.LaunchedEffect(Unit) { host.showSnackbar("விற்றது ₹25", "ரத்து செய்") }
            androidx.compose.material3.SnackbarHost(host) { com.kadai.app.ui.Said(it) }
        }
        phone.shot("said")
    }

    @Test fun messages() {
        val host = androidx.compose.material3.SnackbarHostState()
        lateinit var toasts: com.kadai.app.ui.Toasts
        phone.show {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            toasts = com.kadai.app.ui.Toasts(host, scope, "Undo")
            androidx.compose.material3.SnackbarHost(host) { com.kadai.app.ui.Said(it) }
        }
        fun check(name: String, tone: com.kadai.app.ui.Tone, say: () -> Unit) {
            phone.runOnUiThread(say)
            phone.waitForIdle()
            org.junit.Assert.assertEquals(tone, (host.currentSnackbarData!!.visuals as com.kadai.app.ui.Message).tone)
            phone.shot("said_$name")
        }
        check("done", com.kadai.app.ui.Tone.DONE) { toasts.say("Sold: 1 · ₹25") {} }
        check("warn", com.kadai.app.ui.Tone.WARN) { toasts.warn("This one is already on your shelf") }
        check("failed", com.kadai.app.ui.Tone.FAILED) { toasts.failed("Could not save. Try again.") }
    }
}
