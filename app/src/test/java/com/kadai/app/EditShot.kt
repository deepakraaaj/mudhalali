package com.kadai.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.kadai.app.feature.edit.FindContent
import com.kadai.app.feature.edit.FindUi
import com.kadai.app.feature.edit.Web
import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.kadai.app.data.*
import com.kadai.app.feature.edit.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

private val today = LocalDate.of(2026, 12, 25).toEpochDay()
private val rows = listOf(PackRow(PackKind.SARAM, 16_000, price = "15"), PackRow(PackKind.BOX, 10_000, of = 0, barcode = "8901030875392"))
private val shampoo = Draft(nameTa = "ஷாம்பு", nameEn = "Shampoo", shape = PackShape.SARAM, price = "1", mrp = "1", cost = "0.83", packs = rows)
private val dal = Draft(nameTa = "துவரம் பருப்பு", nameEn = "Toor dal", size = "500 g", picture = "tata_toor", category = "DAL", brand = "Tata Sampann", price = "98", mrp = "105", cost = "84")
private val none = object : EditActions {}

private fun ui(d: Draft, vararg trail: Step, new: Boolean = true) = EditUi(d, trail.toList(), new, today = today, stockMilli = 212_000)

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-$SMALL_PHONE", application = Application::class)
class EditShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private fun edit(name: String, ui: EditUi) { phone.show { EditContent(ui, true, none) }; phone.shot("ta-$name") }

    @Test fun picture() = edit("2-picture", ui(Draft(nameTa = "ப்ரூ காபி", shape = PackShape.JAR), Step.NAME, Step.PICTURE))
    @Test fun pictureChosen() = edit("2-picture-chosen", ui(dal, Step.NAME, Step.PICTURE))
    @Test fun nameTyped() = edit("1-name-typed", ui(Draft(nameTa = "துவரம் பருப்பு", size = "500 g", category = "DAL", brand = "Tata Sampann"), Step.NAME))
    @Test fun group() = edit("1-group", ui(dal, Step.NAME, Step.GROUP))
    @Test fun brand() = edit("1-brand", ui(dal, Step.NAME, Step.BRAND).copy(brands = listOf("Tata Sampann", "Udhaiyam", "Aashirvaad", "Murugan Mills")))
    @Test fun pricePhoto() = edit("3-price-photo", ui(dal, Step.NAME, Step.PICTURE, Step.PRICE))
    @Test fun allPhoto() = edit("5-all-photo", ui(dal, Step.ALL, new = false).copy(stockMilli = 14_000))
    @Test fun qtyPhoto() = edit("4-qty-photo", ui(dal.copy(qty = "24"), Step.NAME, Step.PICTURE, Step.PRICE, Step.QTY))
    @Test fun packShort() { phone.show { Box(Modifier.height(520.dp)) { EditContent(ui(shampoo.copy(editRow = rows[1], editIndex = 1), Step.ALL, Step.PACKS, Step.PACK), true, none) } }; phone.shot("ta-7-pack-short") }

    private fun find(name: String, ui: FindUi, web: Web) {
        phone.show { FindContent(ui, web, "Tata Sampann Toor dal 500 g", {}, {}, {}, {}, {}, {}, {}) { if (it) Box(Modifier.fillMaxSize().background(Color(0xFFE8E8E8)), Alignment.Center) { Text("Google") } } }
        phone.shot("ta-find-$name")
    }
    @Test fun findOpen() = find("open", FindUi(), Web.SHOWN)
    @Test fun findBusy() = find("busy", FindUi(busy = true), Web.SHOWN)
    @Test fun findNone() = find("none", FindUi(problem = R.string.edit_find_none), Web.SHOWN)
    @Test fun findOffline() = find("offline", FindUi(), Web.OFFLINE)
    @Test fun findNoWeb() = find("no-web", FindUi(), Web.NO_BROWSER)
    @Test fun findGot() {
        val photo = java.io.File("src/main/assets/photos/tata_toor.webp").copyTo(java.io.File(phone.activity.cacheDir, "found.webp"), true)
        phone.show { FindContent(FindUi(got = photo.path), Web.SHOWN, "Tata Sampann Toor dal 500 g", {}, {}, {}, {}, {}, {}, {}) {} }
        phone.waitForIdle(); Thread.sleep(700); phone.shot("ta-find-got")
    }

    @Test fun name() = edit("1-name", ui(Draft(), Step.NAME).copy(suggestion = Suggestion("Bru Instant Coffee", "50 g")))
    @Test fun nameHeard() = edit("1-name-heard", ui(Draft(nameTa = "கோபுரம் மஞ்சள் தூள்"), Step.NAME).copy(heard = listOf("கோபுரம் மஞ்சள் தூள்", "கோபுரம் மஞ்சள்", "கோபுர மஞ்சள் தூள்")))
    @Test fun price() = edit("3-price", ui(Draft(nameTa = "பொன்னி அரிசி", picture = "ponni_boiled", shape = PackShape.SACK, unit = com.kadai.app.data.SellUnit.KG, price = "52"), Step.NAME, Step.PICTURE, Step.PRICE))
    @Test fun priceWarn() = edit("3-price-warn", ui(shampoo.copy(price = "1.50"), Step.ALL, Step.PRICE, new = false))
    @Test fun qty() = edit("4-qty", ui(Draft(nameTa = "ப்ரூ காபி", price = "95", qty = "12"), Step.NAME, Step.PICTURE, Step.PRICE, Step.QTY))
    @Test fun qtyBox() = edit("4-qty-box", ui(shampoo.copy(qty = "2", qtyOf = 1, cost = "133", costOf = 1), Step.ALL, Step.QTY, new = false).copy(adding = true))
    @Test fun all() = edit("5-all", ui(shampoo, Step.ALL, new = false))
    @Test fun allNew() = edit("5-all-new", ui(Draft(nameTa = "உருளைக்கிழங்கு சிப்ஸ் பெரிய குடும்ப பாக்கெட்", price = "20", mrp = "18", qty = "5"), Step.PICTURE, Step.QTY, Step.ALL))
    @Test fun packsEmpty() = edit("6-packs-empty", ui(shampoo.copy(packs = emptyList()), Step.ALL, Step.PACKS))
    @Test fun packs() = edit("6-packs", ui(shampoo, Step.ALL, Step.PACKS))
    @Test fun pack() = edit("7-pack", ui(shampoo.copy(editRow = rows[1], editIndex = 1), Step.ALL, Step.PACKS, Step.PACK))
    @Test fun packBad() = edit("7-pack-bad", ui(shampoo.copy(packs = emptyList(), editRow = PackRow(PackKind.BUNDLE, 1_000)), Step.ALL, Step.PACKS, Step.PACK))
    @Test fun cost() = edit("8-cost", ui(shampoo.copy(cost = "133", costOf = 1), Step.ALL, Step.COST, new = false))
    @Test fun expiry() = edit("9-expiry", ui(shampoo.copy(qty = "2", qtyOf = 1), Step.ALL, Step.QTY, Step.EXPIRY, new = false).copy(adding = true))
    @Test fun expiryExact() {
        phone.show { EditContent(ui(shampoo.copy(expiryDay = expiryOf(2027, 9, 17)), Step.ALL, Step.EXPIRY), true, none) }
        phone.onNodeWithText("சரியான தேதி").performClick()
        phone.shot("ta-9-expiry-exact")
    }
    @Test fun code() = edit("10-code", ui(shampoo.copy(barcode = "8901030875392"), Step.ALL, Step.CODE, new = false))

    private val coffee = Product(1, nameEn = "Bru coffee", nameTa = "ப்ரூ காபி", sizeLabel = "50 g", stockMilli = 14_000)
    private val saram = Product(2, nameEn = "Shampoo", nameTa = "ஷாம்பு", shape = PackShape.SARAM, stockMilli = 212_000)
    private val rice = Product(3, picture = "ponni_boiled", nameEn = "Ponni rice", nameTa = "பொன்னி அரிசி", shape = PackShape.SACK, unit = com.kadai.app.data.SellUnit.KG, stockMilli = 12_500)
    private val counts = listOf(CountItem(coffee, emptyList()), CountItem(saram, listOf(Pack(1, 2, PackKind.SARAM, 16_000), Pack(2, 2, PackKind.BOX, 160_000))), CountItem(rice, emptyList()))
    private fun count(name: String, ui: CountUi) { phone.show { CountContent(ui, {}, { _, _ -> }, {}, {}) }; phone.shot("ta-$name") }

    @Test fun countOne() = count("count-1", CountUi(counts))
    @Test fun countPhoto() = count("count-photo", CountUi(listOf(CountItem(Product(9, nameEn = "Toor dal", nameTa = "துவரம் பருப்பு", sizeLabel = "500 g", picture = "tata_toor", stockMilli = 14_000), emptyList())) + counts))
    @Test fun countTyping() {
        phone.show { CountContent(CountUi(counts, 1), {}, { _, _ -> }, {}, {}) }
        phone.onNodeWithText("வேற எண்").performClick()
        phone.shot("ta-count-2")
    }
    @Test fun countEnd() = count("count-3", CountUi(counts, 3, mapOf(1L to 14_000L, 2L to 180_000L)))
    @Test fun countNone() = count("count-none", CountUi(emptyList()))

    @Test fun asks() {
        phone.show { AsksContent(listOf(MissedAsk(1, "பூஸ்ட் 200 கிராம்", 5, 0), MissedAsk(2, "Bru coffee", 1, 0), MissedAsk(3, "கோல்கேட் பல்பொடி பெரிய டப்பா இருந்தா நல்லது", 2, 0)), {}, {}, {}, {}, {}) }
        phone.shot("ta-asks")
    }
    @Test fun asksEmpty() { phone.show { AsksContent(emptyList(), {}, {}, {}, {}, {}) }; phone.shot("ta-asks-empty") }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = Application::class)
class EditEnglishShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private fun edit(name: String, ui: EditUi) { phone.show { EditContent(ui, true, none) }; phone.shot("en-$name") }

    @Test fun picture() = edit("2-picture", ui(Draft(nameEn = "Bru coffee"), Step.NAME, Step.PICTURE))
    @Test fun name() = edit("1-name", ui(Draft(), Step.NAME))
    @Test fun priceEmpty() = edit("3-price", ui(Draft(nameEn = "Bru coffee"), Step.NAME, Step.PICTURE, Step.PRICE))
    @Test fun qty() = edit("4-qty", ui(Draft(nameEn = "Bru coffee", price = "95", qty = "12"), Step.NAME, Step.PICTURE, Step.PRICE, Step.QTY))
    @Test fun all() = edit("5-all", ui(shampoo, Step.ALL, new = false))
    @Test fun pack() = edit("7-pack", ui(shampoo.copy(editRow = rows[1], editIndex = 1), Step.ALL, Step.PACKS, Step.PACK))
}
