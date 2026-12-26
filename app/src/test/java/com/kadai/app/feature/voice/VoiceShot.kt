package com.kadai.app.feature.voice

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kadai.app.KadaiApp
import com.kadai.app.SMALL_PHONE
import com.kadai.app.data.DaySummary
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.PackShape
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.domain.DayResult
import com.kadai.app.domain.DayTotals
import com.kadai.app.kadai
import com.kadai.app.photos
import com.kadai.app.show
import com.kadai.app.shot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-$SMALL_PHONE", application = android.app.Application::class)
class VoiceShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    private val milk = Product(1, picture = "aavin_nice", nameEn = "Aavin milk", nameTa = "ஆவின் பால்", sizeLabel = "500 ml", color = 0x2F6DA8, pricePaise = 2800, stockMilli = 14_000)
    private val shampoo = Product(2, nameEn = "Clinic Plus shampoo", nameTa = "கிளினிக் பிளஸ் ஷாம்பு", shape = PackShape.SARAM, color = 0x6A4C93, pricePaise = 100, stockMilli = 52_000)
    private val big = Product(3, nameEn = "Clinic Plus shampoo", nameTa = "கிளினிக் பிளஸ் ஷாம்பு", sizeLabel = "180 ml", shape = PackShape.BOTTLE, color = 0x3C5AA0, pricePaise = 14500, countedAt = 1)
    private val sugar = Product(4, picture = "sugar", nameEn = "Sugar", nameTa = "சர்க்கரை", shape = PackShape.SACK, color = 0x9C8F7A, unit = SellUnit.KG, pricePaise = 4800, stockMilli = 12_500)
    private val oil = Product(5, nameEn = "Cold pressed groundnut oil", nameTa = "மரச்செக்கு கடலை எண்ணெய் பெரிய பாட்டில்", sizeLabel = "1 litre", shape = PackShape.BOTTLE, color = 0xB8791F)
    private val packs = listOf(Pack(1, 2, PackKind.SARAM, 16_000, 1500), Pack(2, 2, PackKind.BOX, 160_000, 14_000))
    private val ravi = Party(1, PartyKind.CUSTOMER, "ரவி", balancePaise = 45_000, limitPaise = 50_000)
    private val kumar = Party(2, PartyKind.CUSTOMER, "ரவிக்குமார் மளிகை பக்கத்து தெரு", balancePaise = 1_23_450)
    private val agency = Party(3, PartyKind.SUPPLIER, "ஸ்ரீ முருகன் ஏஜென்சி", balancePaise = 12_45_000)

    private fun picture(name: String, content: @Composable () -> Unit) { phone.show(content); phone.photos(); phone.shot(name) }
    private fun card(name: String, d: Draft, language: String = "ta") = picture(name) { CardScreen(d, language, true, {}, {}, {}, {}, {}, {}) }
    private fun answer(name: String, s: VoiceState.ItemAnswer) = picture(name) { ItemAnswerScreen(s, "ta", {}, {}, {}, {}, {}, {}) }

    private val credit = Draft(DraftKind.SALE, "ரவி ரெண்டு பால் கடன்", person = ravi, mode = PayMode.CREDIT, count = Spoken(2000)).withItem(milk, emptyList())

    @Test fun ready() = picture("ready") { ReadyScreen({}, {}, {}) }
    @Test @Config(qualifiers = "en-$SMALL_PHONE") fun readyEnglish() = picture("ready-en") { ReadyScreen({}, {}, {}) }
    @Test fun lost() = picture("lost") { LostScreen(VoiceState.Lost("ரெண்டு பால் மூணு முட்டை", true), {}, {}, {}) }

    @Test fun credit() = card("card-credit", credit.withPerson(ravi.copy(limitPaise = 48_000)))
    @Test @Config(qualifiers = "en-$SMALL_PHONE") fun creditEnglish() = card("card-credit-en", credit.copy(said = "Ravi 2 milk credit", person = ravi.copy(name = "Ravi")), "en")
    @Test fun saram() = card("card-saram", Draft(DraftKind.SALE, "ஒரு சரம் ஷாம்பு", count = Spoken(1000, pack = PackKind.SARAM)).withItem(shampoo, packs))
    @Test fun longNames() = card("card-long", Draft(DraftKind.SALE, "ரவிக்குமார் ரெண்டு மரச்செக்கு கடலை எண்ணெய் கடன்", person = kumar, mode = PayMode.CREDIT, weight = Spoken(250, SellUnit.LITRE)).withItem(oil, emptyList()))
    @Test fun whichPerson() = card("card-who", credit.copy(person = null, personOptions = listOf(ravi, kumar), personWords = "ரவி"))
    @Test fun newPerson() = card("card-new", credit.copy(person = null, personWords = "குமார்"))
    @Test fun whichItem() = card("card-which", Draft(DraftKind.SALE, "ரெண்டு ஷாம்பு", itemOptions = listOf(shampoo, big), itemWords = "ஷாம்பு", count = Spoken(2000)))
    @Test fun paid() = card("card-paid", Draft(DraftKind.PERSON, "ரவி 500 கொடுத்தார்", person = ravi, typedPaise = 50_000, back = true))
    @Test fun unclear() = card("card-direction", Draft(DraftKind.PERSON, "ஏஜென்சி 2000", person = agency, typedPaise = 200_000))
    @Test @Config(application = KadaiApp::class) fun owedLocked() {
        phone.activity.kadai.prefs.setPin("1234")
        picture("answer-owed-locked") { OwedAnswerScreen(VoiceState.OwedAnswer("ஏஜென்சிக்கு எவ்வளவு தரணும்", "ஏஜென்சி", agency, emptyList()), false, {}, {}, {}, {}, {}) }
        phone.onNode(hasText("12,450", substring = true)).assertDoesNotExist()
    }
    @Test fun choosePersonLocked() {
        picture("edit-person-locked") { PersonChooser(listOf(ravi, kumar, agency), "", false, {}, {}, {}) }
        phone.onNode(hasText("12,450", substring = true)).assertDoesNotExist(); phone.onNode(hasText("450", substring = true)).assertExists()
    }
    @Test fun unclearLocked() {
        picture("card-direction-locked") { CardScreen(Draft(DraftKind.PERSON, "ஏஜென்சி 2000", person = agency, typedPaise = 200_000), "ta", false, {}, {}, {}, {}, {}, {}) }
        phone.onNode(hasText("12,450", substring = true)).assertDoesNotExist()
    }
    @Test fun stockIn() = card("card-stock", Draft(DraftKind.STOCK_IN, "பத்து கிலோ சர்க்கரை வந்தது 450 ரூபாய்", weight = Spoken(10_000, SellUnit.KG), saidPaise = 45_000).withItem(sugar, emptyList()))
    @Test fun expense() = card("card-expense", Draft(DraftKind.EXPENSE, "டீ செலவு 50", typedPaise = 5_000, note = "டீ"))
    @Test fun asked() = card("card-asked", Draft(DraftKind.ASKED, "ப்ரூ காபி கேட்டாங்க", note = "ப்ரூ காபி"))

    @Test fun price() = answer("answer-price", VoiceState.ItemAnswer("சர்க்கரை விலை என்ன", "சர்க்கரை", sugar, emptyList(), emptyList(), false))
    @Test fun inStock() = answer("answer-stock", VoiceState.ItemAnswer("ஷாம்பு இருக்கா", "ஷாம்பு", shampoo, packs, emptyList(), true))
    @Test fun inStockPhoto() = answer("answer-stock-photo", VoiceState.ItemAnswer("சர்க்கரை இருக்கா", "சர்க்கரை", sugar, emptyList(), emptyList(), true))
    @Test fun finished() = answer("answer-finished", VoiceState.ItemAnswer("பால் இருக்கா", "பால்", milk.copy(stockMilli = 0, countedAt = 1), emptyList(), emptyList(), true))
    @Test fun notCounted() = answer("answer-unknown", VoiceState.ItemAnswer("எண்ணெய் இருக்கா", "எண்ணெய்", oil, emptyList(), emptyList(), true))
    @Test fun whichAnswer() = answer("answer-which", VoiceState.ItemAnswer("ஷாம்பு விலை", "ஷாம்பு", null, emptyList(), listOf(shampoo, big, milk), false))
    @Test fun noSuchItem() = answer("answer-none", VoiceState.ItemAnswer("லஸ்ஸி விலை", "லஸ்ஸி", null, emptyList(), emptyList(), false))
    @Test fun owed() = picture("answer-owed") { OwedAnswerScreen(VoiceState.OwedAnswer("ரவி எவ்வளவு கடன்", "ரவி", kumar, emptyList()), true, {}, {}, {}, {}, {}) }
    @Test fun today() = picture("answer-today") { TodayCard(VoiceState.TodayAnswer("இன்னைக்கு எப்படி", DaySummary(DayTotals(), 0, null, DayResult(8_45_000, 2_10_000, 65_000, false, 0)))) }
    @Test fun stockedPlain() = picture("stocked-plain") { StockedScreen(VoiceState.Stocked(oil, 1), "ta", {}, {}) }
    @Test fun stocked() = picture("stocked") { StockedScreen(VoiceState.Stocked(sugar, 1), "ta", {}, {}) }

    @Test fun amount() = picture("edit-amount") { AmountEditor(shampoo, Draft(DraftKind.SALE, "", packs = packs, amount = Amount(2000, packs[0])), "ta", {}, {}) }
    @Test fun money() = picture("edit-money") { MoneyEditor(5600, {}, {}) }
    @Test fun choosePerson() = picture("edit-person") { PersonChooser(listOf(ravi, kumar, agency), "குமார்", true, {}, {}, {}) }
    @Test fun chooseItem() = picture("edit-item") { ItemChooser("", {}, listOf(milk, shampoo, big, sugar, oil), "ta", {}, {}) }
}
