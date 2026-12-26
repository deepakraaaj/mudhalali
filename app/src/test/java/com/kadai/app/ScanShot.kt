package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kadai.app.data.*
import com.kadai.app.feature.scan.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-$SMALL_PHONE", application = android.app.Application::class)
class ScanShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    private val today = LocalDate.of(2026, 12, 25).toEpochDay()
    private val lens = Lens(null, false, false)
    private val shampoo = Product(1, soap, "Clinic Plus shampoo", "கிளினிக் பிளஸ் ஷாம்பு", "6 ml", shape = PackShape.SARAM, color = 0x3B6EA8, pricePaise = 100, stockMilli = 142_000)
    private val dal = Product(2, "2", "Toor dal", "உடைத்த துவரம் பருப்பு முதல் தரம் நாட்டு வகை", "500 g", color = 0xC98A1B, pricePaise = 8550, stockMilli = 14_000, picture = "toor_dal")
    private val oil = Product(3, "3", "Sesame oil", "நல்லெண்ணெய்", "1 litre", shape = PackShape.BOTTLE, color = 0x8C5A14, pricePaise = 42000, stockMilli = 0, countedAt = 1, picture = "gold_winner")
    private val seen = listOf(
        Seen(ScannedCode("8901725181222"), null, 1, 0), Seen(ScannedCode("2", today - 4), Found(dal, null), 1, 0),
        Seen(ScannedCode("9"), Found(shampoo, Pack(1, 1, PackKind.BOX, 160_000, 14000)), 3, 0),
        Seen(ScannedCode("3"), Found(oil, null), 1, 0), Seen(ScannedCode("1"), Found(shampoo, null), 1, 0),
    )

    private fun scan(name: String, state: ScanState, lens: Lens = this.lens, language: String = "ta") {
        phone.show { Box(Modifier.fillMaxSize().background(Color(0xFF2A2E33))) { ScanView(state, lens, language, today, ScanActions()) } }
        phone.photos(); phone.shot(name)
    }

    private fun expiry(name: String, state: ExpiryState, lens: Lens = this.lens, language: String = "ta") {
        phone.show { Box(Modifier.fillMaxSize().background(Color(0xFF2A2E33))) { ExpiryView(state, lens, language, today, ExpiryActions()) } }
        phone.photos(); phone.shot(name)
    }

    @Test fun camera() = scan("scan_ta", ScanState())
    @Test @Config(qualifiers = "en-$SMALL_PHONE") fun english() = scan("scan_en", ScanState(), Lens(null, true, true), "en")
    @Test fun many() = scan("scan_many_ta", ScanState(many = true, seen = seen))
    @Test fun type() = scan("scan_type_ta", ScanState(ScanStep.TYPE, typed = "8901030865276", typedWrong = true))
    @Test fun unknown() = scan("scan_unknown_ta", ScanState(ScanStep.UNKNOWN, unknown = ScannedCode("8901725181222")))
    @Test fun list() = scan("scan_list_ta", ScanState(ScanStep.LIST, true, seen = seen))
    @Test fun ask() = scan("scan_ask_ta", ScanState(), Lens(Trouble.ASK))
    @Test fun blocked() = scan("scan_blocked_ta", ScanState(), Lens(Trouble.BLOCKED))
    @Test fun broken() = scan("scan_broken_ta", ScanState(), Lens(Trouble.BROKEN))

    private val march = PrintedDate(LocalDate.of(2027, 3, 31).toEpochDay(), true)
    @Test fun date() = expiry("expiry_ta", ExpiryState(product = dal))
    @Test fun dateRead() = expiry("expiry_read_ta", ExpiryState(product = dal, read = march))
    @Test @Config(qualifiers = "en-$SMALL_PHONE") fun dateReadEnglish() = expiry("expiry_read_en", ExpiryState(product = dal, read = march), language = "en")
    @Test fun dateGone() = expiry("expiry_gone_ta", ExpiryState(product = dal, read = PrintedDate(today - 10, false)))
    @Test fun pick() = expiry("expiry_pick_ta", ExpiryState(product = shampoo, picking = true))
    @Test fun picked() = expiry("expiry_picked_ta", ExpiryState(product = dal, read = PrintedDate(LocalDate.of(2027, 9, 15).toEpochDay(), false), picking = true))

    private companion object { const val soap = "8901030865275" }
}
