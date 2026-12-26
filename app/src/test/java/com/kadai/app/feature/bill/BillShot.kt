package com.kadai.app.feature.bill

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kadai.app.KadaiApp
import com.kadai.app.SMALL_PHONE
import com.kadai.app.data.*
import com.kadai.app.photos
import com.kadai.app.shot
import com.kadai.app.show
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-$SMALL_PHONE", application = KadaiApp::class)
class BillShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    private val paper by lazy {
        Bitmap.createBitmap(900, 1200, Bitmap.Config.ARGB_8888).also { b ->
            val c = Canvas(b); c.drawColor(Color.rgb(246, 244, 238))
            val ink = Paint().apply { color = Color.rgb(40, 44, 60); textSize = 19f; typeface = android.graphics.Typeface.MONOSPACE; isAntiAlias = true }
            AGENCY.trimIndent().lines().forEachIndexed { i, l -> c.drawText(l, 30f, 60f + i * 34, ink) }
        }
    }
    private val file by lazy { File.createTempFile("page", ".png").also { f -> f.outputStream().use { paper.compress(Bitmap.CompressFormat.PNG, 90, it) } }.path }
    private fun strip(row: Int) = Bitmap.createBitmap(paper, 0, 30 + row * 34, 900, 50).asImageBitmap()

    private val shampoo = Stocked(Product(1, nameEn = "Clinic Plus Shampoo", nameTa = "கிளினிக் பிளஸ் ஷாம்பு", sizeLabel = "6 ml", shape = PackShape.SARAM, color = 0x355C8A, pricePaise = 200, costPaise = 180), listOf(Pack(1, 1, PackKind.SARAM, 16_000), Pack(2, 1, PackKind.BOX, 320_000)))
    private val soap = Stocked(Product(2, nameEn = "Hamam Soap", nameTa = "ஹமாம் சோப்", sizeLabel = "100 g", shape = PackShape.BOX, color = 0x2F6F5E, pricePaise = 4500, costPaise = 3700))
    private val masala = Stocked(Product(3, nameEn = "Aachi Kashmiri Chilli Powder", nameTa = "ஆச்சி காஷ்மீரி மிளகாய்த்தூள்", sizeLabel = "100 g", color = 0x9A3B45, pricePaise = 5000, picture = "dried_long_chilli"))
    private val masala2 = Stocked(Product(4, nameEn = "Aachi Chilli Powder", nameTa = "ஆச்சி மிளகாய்த்தூள்", sizeLabel = "50 g", color = 0xC48A12, pricePaise = 2600, picture = "aachi_sambar"))
    private val items = listOf(shampoo, soap, masala, masala2).associateBy { it.product.id }
    private val read = readBill(listOf(printed(AGENCY)))
    private val lines = read.lines.mapIndexed { i, l -> DraftLine(i, l, productId = when (i) { 0 -> 1L; 1 -> 2L; else -> null }, guesses = if (i == 2) listOf(3L, 4L) else emptyList()).let { if (i == 3) it.itemIsNew() else it } }
    private val draft by lazy { Draft(1, DraftState.READY, listOf(file), "SRI LAKSHMI AGENCIES", null, "SLA/2041", 20_000, 424_200, 20_200, null, lines) }
    private val suppliers = listOf("ஸ்ரீ லட்சுமி ஏஜென்சீஸ்", "Kaveri Distributors", "பாலாஜி டிரேடர்ஸ்", "Vaigai Marketing").mapIndexed { i, n -> Party(i + 1L, PartyKind.SUPPLIER, n) }
    private fun ui(vararg of: DraftLine, d: Draft = draft) = ReviewUi(false, d.copy(lines = if (of.isEmpty()) d.lines else of.toList()), items, suppliers = suppliers)

    private fun list(name: String, ui: ReviewUi, language: String = "ta", tap: String? = null) {
        phone.show { androidx.compose.runtime.key(name) { BillList(ui, language, {}, {}, {}, {}, { _, _ -> }, {}, {}) } }
        tap?.let { phone.onNodeWithText(it).performClick() }
        phone.photos(); phone.shot(name)
    }
    private fun ask(name: String, line: DraftLine, row: Int, step: Step, language: String = "ta", tap: String? = null) {
        phone.show { BillAsk(ui(*lines.map { if (it.key == line.key) line else it }.toTypedArray()), line, step, strip(row), language, {}, { listOf(masala, masala2) }) {} }
        tap?.let { phone.onNodeWithText(it).performClick() }
        phone.photos(); phone.shot(name)
    }
    @Composable private fun Capture(ui: CaptureUi, drafts: List<Draft>, allowed: Boolean) = BillCapture(ui, drafts, allowed, {}, {}, {}, {}, {}, {}, {}, {}, {}) {}

    @Test fun capture() {
        phone.show { Capture(CaptureUi(), emptyList(), true) }; phone.photos(); phone.shot("capture")
        phone.show { Capture(CaptureUi(listOf(file, "$file.")), listOf(draft, draft.copy(id = 2, state = DraftState.READING, supplierName = "")), true) }; phone.photos(); phone.shot("capture_pages")
        phone.show { Capture(CaptureUi(), emptyList(), false) }; phone.photos(); phone.shot("capture_denied")
    }

    @Test fun states() {
        phone.show { BillReading(draft) {} }; phone.photos(); phone.shot("reading")
        phone.show { BillUnreadable(draft, {}, {}, {}) }; phone.photos(); phone.shot("unreadable")
        phone.show { BillSaved(listOf(NeedsDate(1, shampoo.product), NeedsDate(2, soap.product)), "ta", {}, {}) }; phone.photos(); phone.shot("saved")
    }

    @Test fun lists() {
        val ok = lines.map { it.copy(productId = it.productId ?: 3L.takeIf { _ -> it.fresh == null }, answered = Step.entries.toSet()) }
        list("list_fine", ui(*ok.toTypedArray()), tap = "ஹமாம் சோப் 100\u00A0g")
        list("list", ui())
        list("list_missing", ui(lines[0], lines[1]))
        list("list_empty", ui(d = Draft(1, DraftState.READY)))
    }

    @Test @Config(qualifiers = SMALL_PHONE) fun english() {
        list("en_list", ui(), "en")
        ask("en_unit", lines[0].copy(read = lines[0].read.copy(unit = null), unit = null), 6, Step.UNIT, "en")
        phone.show { BillPay(ui(), {}, {}, PayMode.CREDIT) }; phone.photos(); phone.shot("en_pay")
        phone.show { Capture(CaptureUi(listOf(file)), emptyList(), true) }; phone.photos(); phone.shot("en_capture")
    }

    @Test fun questions() {
        ask("ask_item", lines[2], 8, Step.ITEM)
        ask("ask_new", lines[3], 10, Step.NEW)
        ask("ask_unit", lines[0].copy(unit = null), 6, Step.UNIT)
        ask("ask_holds", lines[0].copy(productId = 2), 6, Step.HOLDS)
        ask("ask_qty", lines[1].copy(read = lines[1].read.copy(qtyMilli = 21_000, doubts = setOf(Doubt.MATH)), qtyMilli = 21_000), 7, Step.QTY)
        ask("ask_amount", lines[1].copy(amountPaise = null), 7, Step.AMOUNT, tap = "வேறு எண்")
        ask("ask_received", lines[0], 6, Step.RECEIVED)
        ask("ask_scheme", lines[1].copy(qtyMilli = 20_000, read = lines[1].read.copy(qtyMilli = 20_000, scheme = Scheme(10, 1), doubts = setOf(Doubt.SCHEME))), 7, Step.RECEIVED)
        ask("ask_price", lines[1], 7, Step.PRICE)
        val hand = blankLine(9)
        phone.show { BillAsk(ui(hand, d = Draft(1, DraftState.READY)), hand, Step.ITEM, null, "ta", {}, { emptyList() }) {} }; phone.photos(); phone.shot("ask_hand")
    }

    @Test fun pay() {
        phone.show { BillPay(ui(), {}, {}, PayMode.CREDIT) }; phone.photos(); phone.shot("pay")
        val short = lines[0].receivedIs(320_000, shampoo)
        phone.show { BillPay(ui(short, lines[1], d = draft.copy(supplierId = 1)), {}, {}, PayMode.CASH) }; phone.photos(); phone.shot("pay_known")
    }
}
