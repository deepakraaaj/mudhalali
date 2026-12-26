package com.kadai.app

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.kadai.app.data.*
import com.kadai.app.feature.brain.*
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-" + SMALL_PHONE, application = android.app.Application::class)
class BrainShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()

    private val today = 20812L
    private val shampoo = Product(1, nameEn = "Clinic Plus shampoo", nameTa = "கிளினிக் பிளஸ் ஷாம்பு", sizeLabel = "6 ml", shape = PackShape.SARAM, color = 0x2F5D9B, pricePaise = 200, mrpPaise = 200, costPaise = 160, supplierId = 1)
    private val atta = Product(2, picture = "aashirvaad_atta", nameEn = "Aashirvaad Select whole wheat atta", nameTa = "ஆசீர்வாத் செலக்ட் முழு கோதுமை மாவு", sizeLabel = "5 kg", color = 0xB5651D, pricePaise = 32_500, mrpPaise = 34_000, costPaise = 29_000, supplierId = 1)
    private val milk = Product(3, picture = "group_biscuit", nameEn = "Good Day biscuit", nameTa = "குட் டே பிஸ்கட்", sizeLabel = "200 g", shape = PackShape.BOX, color = 0xC98A1B, pricePaise = 4000, mrpPaise = 4000, costPaise = 3300, supplierId = 1)
    private val oil = Product(4, picture = "gold_winner", nameEn = "Gold Winner oil", nameTa = "கோல்டு வின்னர் எண்ணெய்", sizeLabel = "1 litre", shape = PackShape.BOTTLE, color = 0xC7921A, pricePaise = 15_500, costPaise = 14_200, supplierId = 1)
    private val dal = Product(5, picture = "toor_dal", nameEn = "Toor dal", nameTa = "துவரம் பருப்பு", unit = SellUnit.KG, shape = PackShape.SACK, color = 0xC98A1B, pricePaise = 16_000, costPaise = 14_000, supplierId = 1)
    private val saram = Pack(1, 1, PackKind.SARAM, 16_000)
    private val box = Pack(2, 1, PackKind.BOX, 160_000)
    private val raja = Party(1, PartyKind.SUPPLIER, "ராஜா ஏஜென்சீஸ்", balancePaise = 1_245_000, visitDays = 1 shl 4, takesReturns = true)
    private val kumar = Party(9, PartyKind.CUSTOMER, "குமார் (மெக்கானிக் கடை)", balancePaise = 184_000)

    private fun batch(id: Long, qty: Long, left: Long, cost: Long) = Batch(id, 1, qty * 1000, today + left, cost, 1, null, today - 60)

    private val actions = listOf(
        Action(Kind.EXPIRED, "a", 6600, product = milk, batch = batch(1, 2, -3, 3300), qtyMilli = 2000, days = -3),
        Action(Kind.REORDER, "REORDER:of:1", 87_040, atLeast = true, product = shampoo, party = raja, count = 6),
        Action(Kind.COLLECT, "c", 184_000, party = kumar, days = 42),
        Action(Kind.OFFER, "d", 87_000, product = atta, batch = batch(2, 3, 9, 29_000), qtyMilli = 3000, days = 9),
        Action(Kind.RETURN, "e", 26_400, product = milk, party = raja, batch = batch(3, 8, 21, 3300), qtyMilli = 8000, days = 21),
        Action(Kind.PAY, "f", 540_000, party = raja, days = -2),
        Action(Kind.SLOW, "g", 71_000, product = oil, days = 63, sure = true),
        Action(Kind.SLOW, "h", null, product = atta, days = 52, sure = false),
        Action(Kind.CLOSE, "i"), Action(Kind.COUNT, "COUNT", count = 12, product = dal, days = 40),
        Action(Kind.FRONT, "j", 1600, product = shampoo, batch = batch(2, 30, 18, 160), qtyMilli = 10_000, days = 18),
    )

    private val full = TodayState(
        today, "முருகன் ஸ்டோர்ஸ்", actions.take(3), listOf(Visit(raja, 6, 2), Visit(raja.copy(id = 2, name = "ஆவின் பால்"), 0, 0)),
        46_000, 5, festivalsAhead(today, 2)[1], actions.drop(3), listOf(Best(shampoo, 12_340), Best(milk, 8_100)), emptyList(),
    )

    private fun long(name: String, state: TodayState, group: Int? = null, money: Boolean = true) { phone.show { Today(state, money, openGroup = group) }; phone.photos(); phone.shot(name) }

    @Test fun today1() = long("today_ta", full)
    @Config(qualifiers = "ta-w360dp-h2000dp-xhdpi")
    @Test fun todayWhole() = long("today_ta_whole", full, R.string.brain_g_slow)
    @Config(qualifiers = "ta-w360dp-h2000dp-xhdpi")
    @Test fun todayOthers() = long("today_ta_others", full.copy(cards = actions.subList(3, 6) , more = actions, festival = festivalsAhead(today, 3)[2]), R.string.brain_g_sell, false)
    @Config(qualifiers = "ta-w360dp-h2000dp-xhdpi")
    @Test fun todayRest() = long("today_ta_rest", full.copy(cards = actions.drop(6)))
    @Config(qualifiers = "en-" + SMALL_PHONE)
    @Test fun todayEnglish() = long("today_en", full.copy(shopName = "Murugan Stores"))
    @Test fun todayNew() = long("today_new", TodayState(today, "", festival = festivalsAhead(today, 1)[0], steps = Step.entries))
    @Test fun todayCalm() = long("today_calm", TodayState(today, "முருகன் ஸ்டோர்ஸ்", savedPaise = 46_000, asks = 5, festival = festivalsAhead(today, 3)[2]))
    @Test fun todayCalmBare() = long("today_calm_bare", TodayState(today, "முருகன் ஸ்டோர்ஸ்", festival = festivalsAhead(today, 1)[0]))

    private val sales = SalesList(
        today, raja,
        listOf(GiveBack(milk, emptyList(), batch(3, 8, 21, 3300), 8000, 26_400)),
        listOf(Buy(shampoo, listOf(saram, box), 4000, Order(box, 2)), Buy(atta, emptyList(), 0, Order(null, 6)), Buy(dal, emptyList(), 2500, null)),
        listOf(Buy(oil, emptyList(), 14_000, null)), listOf(oil to Slow(63, 71_000, true)), listOf(Rise(atta, 28_000, 29_000)),
    )

    @Config(qualifiers = "ta-w360dp-h1500dp-xhdpi")
    @Test fun salesman() { phone.show { SalesmanList(sales, emptyMap(), true) }; phone.photos(); phone.shot("salesman_ta") }
    @Config(qualifiers = "en-" + SMALL_PHONE)
    @Test fun salesmanEnglish() { phone.show { SalesmanList(sales.copy(party = raja.copy(name = "Raja Agencies", takesReturns = null)), emptyMap(), true) }; phone.photos(); phone.shot("salesman_en") }
    @Test fun salesmanChange() {
        var edits by mutableStateOf(emptyMap<Long, Order>())
        phone.show { SalesmanList(sales.copy(giveBack = emptyList()), edits, true, onOrder = { id, o -> edits = edits + (id to o) }) }
        phone.onNodeWithText("கிளினிக்", substring = true).performClick()
        phone.onNodeWithText("சரம்").performClick()
        assertEquals("the same amount in the smaller pack", Order(saram, 20), edits[1L])
        phone.photos(); phone.shot("salesman_change")
        phone.onNodeWithText("துவரம்", substring = true).performClick()
        assertEquals("one tap puts an item of unknown need on the list", Order(null, 1), edits[5L])
    }
    @Test fun salesmanEmpty() { phone.show { SalesmanList(SalesList(today, raja.copy(visitDays = 1, balancePaise = 0)), emptyMap(), true) }; phone.photos(); phone.shot("salesman_empty") }
    @Test fun giveBack() { phone.show { GiveBackPage(sales.giveBack[0], true) }; phone.photos(); phone.shot("giveback_ta") }

    @Test fun message() {
        val text = phone.activity.resources.listText(sales, mapOf(4L to Order(null, 3)), true, "முருகன் ஸ்டோர்ஸ்", java.util.Locale.forLanguageTag("ta"))
        File(System.getProperty("shots")!!, "message.txt").apply { parentFile!!.mkdirs() }.writeText(text)
        org.junit.Assert.assertTrue(text, "2 பெட்டி" in text && "₹280 → ₹290" in text && "₹12,450" in text)
        val locked = phone.activity.resources.listText(sales, emptyMap(), false, "", java.util.Locale.forLanguageTag("ta"))
        org.junit.Assert.assertFalse(locked, "₹" in locked)
    }

    private fun offer(p: Product, left: Long, qty: Long, running: Offer? = null) =
        OfferState(today, "முருகன் ஸ்டோர்ஸ்", p, qty, today + left, p.costPaise, suggestOffer(p.pricePaise, p.mrpPaise, p.costPaise, left, qty), running)

    /** Shows the offer screen and saves the full-size poster it would share. */
    private fun offerShot(name: String, state: OfferState) {
        lateinit var layer: GraphicsLayer
        phone.show { layer = rememberGraphicsLayer(); OfferPage(state, true, layer) }
        phone.photos(); phone.shot("offer_$name")
        val poster = runBlocking { layer.toImageBitmap() }.asAndroidBitmap()
        org.junit.Assert.assertEquals(1080 to 1350, poster.width to poster.height)
        File(System.getProperty("shots")!!, "poster_$name.png").outputStream().use { poster.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }

    @Test fun offerBiscuit() = offerShot("biscuit", offer(milk, 9, 8000))
    @Test fun offerNoPhoto() = offerShot("plain", offer(atta.copy(picture = ""), 9, 3000))
    @Test fun offerDear() = offerShot("dear", offer(oil.copy(nameTa = "மரச்செக்கு கடலை எண்ணெய் பெரிய குடும்ப பாட்டில்", sizeLabel = "15 litre", pricePaise = 3_45_050), 18, 2000))
    @Config(qualifiers = "en-" + SMALL_PHONE)
    @Test fun offerNoPhotoEnglish() = offerShot("plain_en", offer(milk.copy(picture = ""), 9, 8000).copy(shopName = "Murugan Stores"))
    @Test fun offerBundle() = offerShot("bundle", offer(shampoo, 18, 90_000))
    @Test fun offerRunning() = offerShot("running", offer(atta, 9, 3000, Offer(1, 2, 29_500, 32_500, today + 7, true, 0)))
    @Config(qualifiers = "en-" + SMALL_PHONE)
    @Test fun offerEnglish() = offerShot("en", offer(oil, 5, 6000).copy(shopName = "Murugan Stores"))

    @Test fun festivals() { phone.show { Festivals(today, festivalsAhead(today, 14)) }; phone.photos(); phone.shot("festivals_ta") }
    @Config(qualifiers = "en-w360dp-h2600dp-xhdpi")
    @Test fun festivalsEnglish() { phone.show { Festivals(today, festivalsAhead(today, 14)) }; phone.photos(); phone.shot("festivals_en") }

    @Test fun `every festival names its photos first, the same way in both languages`() {
        val english = phone.activity.createConfigurationContext(android.content.res.Configuration().apply { setLocale(java.util.Locale.ENGLISH) }).resources
        for (f in Festival.entries) {
            val (ta, en) = listOf(phone.activity.resources, english).map { it.getString(f.items).split(", ") }
            assertEquals(f.name, en.size, ta.size); org.junit.Assert.assertTrue(f.name, en.size > f.photos.size)
            for (photo in f.photos) phone.activity.assets.open("photos/$photo.webp").close()
        }
    }

    @Test fun `a group of thousands opens with only the rows on the screen`() {
        val many = (1L..3000L).map { Action(Kind.COUNT, "COUNT:$it", product = dal.copy(id = it, nameTa = "பொருள் $it"), days = 40) }
        phone.show { Today(TodayState(today, "", more = many), true) }
        phone.onNodeWithText("3000").performClick()
        phone.shot("today_many")
        org.junit.Assert.assertTrue(phone.onAllNodes(hasText("பொருள்", substring = true)).fetchSemanticsNodes().size in 1..30)
        phone.onNode(hasScrollAction()).performScrollToNode(hasText("பொருள் 200", substring = true))
        phone.shot("today_many_end")
    }

    @Test fun `a very long list is sent as a file, a normal one as a message`() {
        val app = org.robolectric.Shadows.shadowOf(phone.activity)
        sendText(phone.activity, "98765 43210", "பால் 2")
        assertEquals("wa.me", app.nextStartedActivity.data!!.host)
        val text = "கோல்டு வின்னர் எண்ணெய் – 2 பெட்டி\n".repeat(20_000)
        sendText(phone.activity, "98765 43210", text)
        val sent = app.nextStartedActivity
        val parcel = android.os.Parcel.obtain().also { sent.writeToParcel(it, 0) }
        org.junit.Assert.assertTrue("${parcel.dataSize()}", parcel.dataSize() < 10_000)
        assertEquals("list.txt", sent.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)!!.lastPathSegment)
        assertEquals(text, File(phone.activity.cacheDir, "shared/list.txt").readText())
    }
}
