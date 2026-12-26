package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.Alignment
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performScrollTo
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.compose.collectAsLazyPagingItems
import com.kadai.app.data.*
import com.kadai.app.feature.shelf.*
import kotlinx.coroutines.flow.flowOf
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val DAY = 20_800L
private const val AT = DAY * 86_400_000 + 36_000_000

private val shampoo = Product(1, nameEn = "Clinic Plus Shampoo", nameTa = "கிளினிக் பிளஸ் ஷாம்பு", sizeLabel = "6 ml", shape = PackShape.SARAM, color = 0x6A4C93, pricePaise = 100, costPaise = 83, stockMilli = 212_000, nextExpiryDay = DAY + 200)
private val shampooPacks = listOf(Pack(1, 1, PackKind.SARAM, 16_000, 1500), Pack(2, 1, PackKind.BOX, 160_000, 14_000))
private val dal = Product(2, nameEn = "Toor dal", nameTa = "துவரம் பருப்பு", unit = SellUnit.KG, picture = "toor_dal", shape = PackShape.SACK, color = 0xC98A1B, pricePaise = 165_00, costPaise = 142_00, stockMilli = 12_500, nextExpiryDay = DAY + 26)
private val milk = Product(3, nameEn = "Milk", nameTa = "பால்", sizeLabel = "500 ml", picture = "aavin_nice", color = 0x2468B4, pricePaise = 30_00, costPaise = 27_50, stockMilli = 6_000, nextExpiryDay = DAY - 1)
private val oil = Product(4, nameEn = "Gold Winner Sunflower oil", nameTa = "கோல்ட் வின்னர் சூரியகாந்தி எண்ணெய்", sizeLabel = "15 litre", shape = PackShape.TIN, color = 0xC48A12, pricePaise = 2_345_50, stockMilli = 2_000)
private val catalogue = listOf(
    shampoo, dal, milk, oil,
    Product(5, nameEn = "Tea", nameTa = "தேயிலை தூள்", sizeLabel = "250 g", shape = PackShape.BOX, color = 0x7A2E1D, pricePaise = 95_00),
    Product(6, nameEn = "Ghee", nameTa = "நெய்", sizeLabel = "200 ml", shape = PackShape.JAR, color = 0xC7921A, pricePaise = 185_00, stockMilli = 4_000, nextExpiryDay = DAY + 9),
    Product(7, nameEn = "Egg", nameTa = "முட்டை", shape = PackShape.TRAY, color = 0x8E8A83, pricePaise = 6_50, stockMilli = 74_000),
    Product(8, nameEn = "Sesame oil", nameTa = "நல்லெண்ணெய்", sizeLabel = "1 litre", shape = PackShape.BOTTLE, color = 0x8C5A14, stockMilli = 1_000),
    Product(9, nameEn = "Salt", nameTa = "உப்பு", sizeLabel = "1 kg", color = 0x2A5D8F, pricePaise = 24_00, stockMilli = 18_000),
    Product(10, nameEn = "Biscuits", nameTa = "பிஸ்கட்", sizeLabel = "100 g", shape = PackShape.BOX, color = 0xA02A5B, pricePaise = 10_00, stockMilli = 31_000),
)

private fun dal(id: Long, en: String, ta: String, picture: String, price: Long, stock: Long, size: String = "", expiry: Long? = null) =
    Product(id, nameEn = en, nameTa = ta, sizeLabel = size, unit = if (size == "") SellUnit.KG else SellUnit.PIECE, picture = picture, pricePaise = price, stockMilli = stock, nextExpiryDay = expiry, category = "DAL", countedAt = 1)
private val dals = listOf(
    dal(20, "Toor dal", "துவரம் பருப்பு", "toor_dal", 165_00, 12_500), dal(21, "Udhayam toor dal", "உதயம் துவரம் பருப்பு", "udhaiyam_toor", 182_00, 9_000, "1 kg"),
    dal(22, "Tata Sampann toor dal", "டாடா சம்பன் துவரம் பருப்பு", "tata_toor", 199_00, 4_000, "1 kg", DAY + 12), dal(23, "Urad dal", "உளுத்தம் பருப்பு", "urad_split", 138_00, 7_250),
    dal(24, "Udhayam urad dal", "உதயம் உளுத்தம் பருப்பு", "udhaiyam_urad", 152_00, 0, "1 kg"), dal(25, "Moong dal", "பாசிப் பருப்பு", "moong_dal", 124_00, 6_000),
    dal(26, "Chana dal", "கடலைப் பருப்பு", "chana_dal", 92_00, 11_000), dal(27, "Green gram", "பச்சைப் பயறு", "green_gram", 118_00, 3_500), dal(28, "Black chickpeas", "கருப்பு கொண்டைக்கடலை", "chickpea_black", 88_00, 5_000),
)

abstract class ShelfShots(private val language: String) {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val counts = mapOf(ShelfFilter.ALL to 50_000, ShelfFilter.SELL_FIRST to 128, ShelfFilter.LOW to 46, ShelfFilter.FINISHED to 312)
    private val people = listOf(
        Party(1, PartyKind.CUSTOMER, "ரவி", balancePaise = 1_250_00, limitPaise = 1_260_00, lastEntryAt = 9), Party(2, PartyKind.CUSTOMER, "செல்வி அக்கா (பால் கடை)", balancePaise = 340_00, lastEntryAt = 5),
        Party(3, PartyKind.CUSTOMER, "Murugan", lastEntryAt = 3),
    )

    protected fun shelf(name: String, list: List<Product>, search: String = "", filter: ShelfFilter = ShelfFilter.ALL, counts: Map<ShelfFilter, Int> = this.counts, place: Place? = Place(filter = filter), brands: List<GroupCount> = emptyList()) {
        val still = LoadState.NotLoading(true)
        val pages = flowOf(PagingData.from(list.map { ShelfItem("${it.id}", it) }, LoadStates(still, still, still)))
        phone.show { ShelfContent(pages.collectAsLazyPagingItems(), ShelfInfo(DAY, counts, mapOf(6L to 150_00L), listOf(GroupCount("DAL", 14, 0), GroupCount("RICE", 9, 0), GroupCount("OIL", 11, 0), GroupCount("DAIRY", 21, 0), GroupCount("", 3, 0))), "முருகன் ஸ்டோர்ஸ்", search, place, brands, language, {}, {}, {}, {}, {}, {}) }
        phone.shot("shelf-$name-$language")
    }

    protected fun product(name: String, info: ProductInfo, cart: Cart = Cart(Pick.Amount(1_000)), note: String? = null, cost: Boolean = true) {
        phone.show { ProductContent(info, cart, cost, language, note?.let { SaleNote(it) {} }, ProductActions()) }
        phone.shot("product-$name-$language")
    }

    @Test fun shelf() = shelf("full", catalogue)
    @Test fun front() = shelf("front", emptyList(), place = null)
    private val daily = listOf(
        Daily(Product(11, nameEn = "Eggs", nameTa = "முட்டை", pricePaise = 6_50, priceDay = DAY, picture = "eggs")),
        Daily(Product(12, nameEn = "Big onion", nameTa = "பெரிய வெங்காயம்", unit = SellUnit.KG, pricePaise = 42_00, priceDay = DAY - 1, picture = "onion")),
        Daily(Product(13, nameEn = "Small onion", nameTa = "சின்ன வெங்காயம்", unit = SellUnit.KG, picture = "small_onion")),
        Daily(Product(14, nameEn = "Tomato", nameTa = "தக்காளி", unit = SellUnit.KG, pricePaise = 30_00, picture = "tomato")),
    )
    @Test fun daily() { phone.show { Box(androidx.compose.ui.Modifier.fillMaxWidth()) { DailyRow(daily, DAY, language, {}, {}) } }; phone.photos(); phone.shot("daily-$language") }
    @Test fun dailySheet() { phone.show { Box(androidx.compose.ui.Modifier.fillMaxWidth()) { DailySheet(daily[1], language) {} } }; phone.photos(); phone.shot("sheet-daily-$language") }
    @Test fun group() = shelf("dal", dals, place = Place("DAL"), brands = listOf(GroupCount("Aashirvaad", 1, 0), GroupCount("Tata Sampann", 3, 0), GroupCount("Udhayam", 2, 0), GroupCount("", 8, 0)))
    @Test fun saram() = product("saram", ProductInfo(shampoo, shampooPacks, listOf(Batch(1, 1, 52_000, DAY + 26, receivedDay = 1), Batch(2, 1, 160_000, DAY + 200, receivedDay = 2)), null, DAY), Cart(Pick.Whole(1)))
    @Test fun loose() = product("loose", ProductInfo(dal, listOf(Pack(3, 2, PackKind.SACK, 25_000, 4_000_00)), listOf(Batch(1, 2, 12_500, DAY + 26, receivedDay = 1)), null, DAY), Cart(Pick.Amount(250), 3))
    @Test fun expired() = product("expired", ProductInfo(milk, emptyList(), listOf(Batch(1, 3, 2_000, DAY - 1, receivedDay = 1), Batch(2, 3, 4_000, DAY + 4, receivedDay = 1)), null, DAY))

    protected fun sheet(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        phone.show { Box(androidx.compose.ui.Modifier.fillMaxWidth(), Alignment.TopCenter) { content() } }
        phone.shot("sheet-$name-$language")
    }
    protected fun countSheet() = sheet("count") { CountSheet(shampoo, shampooPacks) {} }
    protected fun customers(search: String) = sheet("customers-${search.length}") { CustomerSheet(15_00, people, {}, search, {}, {}) {} }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-$SMALL_PHONE", application = android.app.Application::class)
class ShelfTamilShot : ShelfShots("ta") {
    @Test fun emptyShop() = shelf("empty", emptyList(), counts = ShelfFilter.entries.associateWith { 0 })
    @Test fun notFound() = shelf("notfound", emptyList(), "புரூ காபி 200 கிராம்")
    @Test fun noneLow() = shelf("nonelow", emptyList(), filter = ShelfFilter.LOW)
    @Test fun long() = product("long", ProductInfo(oil, emptyList(), listOf(Batch(1, 4, 2_000, null, receivedDay = 1)), null, DAY), Cart(Pick.Amount(1_000), 12))
    @Test fun offer() = product("offer", ProductInfo(milk.copy(nextExpiryDay = DAY + 2), emptyList(), listOf(Batch(1, 3, 6_000, DAY + 2, receivedDay = 1)), Offer(1, 3, 25_00, 30_00, DAY + 2, true, 0), DAY), note = "விற்றது: 1 · ₹25")
    @Test fun finishedNoPrice() = product("finished", ProductInfo(catalogue[4].copy(pricePaise = 0), emptyList(), emptyList(), null, DAY))
    @Test fun money() = product("money", ProductInfo(dal, emptyList(), listOf(Batch(1, 2, 12_500, DAY + 26, receivedDay = 1)), null, DAY), Cart(Pick.Money(20_00)))
    private val past = listOf(
        PastMove(StockMove(5, 3, MoveType.SOLD, 2_000, 60_00, 55_00, PayMode.CREDIT, 1, at = AT), "செல்வி அக்கா (பால் கடை)"),
        PastMove(StockMove(4, 3, MoveType.SOLD, 1_000, 30_00, 27_50, PayMode.CASH, at = AT - 600_000)),
        PastMove(StockMove(3, 3, MoveType.WASTED, 2_000, costPaise = 55_00, at = AT - 5_000_000)),
        PastMove(StockMove(2, 3, MoveType.COUNT_DOWN, 1_000, at = AT - 6_000_000)),
        PastMove(StockMove(1, 3, MoveType.IN, 12_000, costPaise = 330_00, at = AT - 200_000_000), goodsMilli = 6_000, billed = true),
    )
    @Test fun lately() {
        phone.show { ProductContent(ProductInfo(milk.copy(nextExpiryDay = DAY + 2), emptyList(), listOf(Batch(1, 3, 6_000, DAY + 2, receivedDay = 1)), null, DAY, past), Cart(Pick.Amount(1_000)), true, "ta", null, ProductActions()) }
        phone.shot("product-lately-top-ta")
        phone.onAllNodesWithContentDescription("ரத்து செய்").onLast().performScrollTo()
        phone.shot("product-lately-ta")
    }
    @Test fun takeBackCredit() = sheet("back-credit") { TakeBackSheet(past[0], SellUnit.PIECE, emptyList(), {}) {} }
    @Test fun takeBackStock() = sheet("back-stock") { TakeBackSheet(past[4], SellUnit.PIECE, emptyList(), {}) {} }
    @Test fun counting() = countSheet()
    @Test fun people() = customers("")
    @Test fun newPerson() = customers("கும")
    @Test fun weight() = sheet("weight") { WeightSheet(SellUnit.KG, { "₹41.25" }) {} }
    @Test fun rupees() = sheet("rupees") { RupeeSheet("எத்தனை ரூபாய்க்கு?", "சரி", listOf(5_00, 10_00, 20_00, 50_00)) {} }
    @Test fun lawful() = sheet("expired") { ExpiredSheet("1 சரம் + 4", {}) {} }
    @Test fun throwing() = sheet("throw") { ThrowSheet("2", {}) {} }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = SMALL_PHONE, application = android.app.Application::class)
class ShelfEnglishShot : ShelfShots("en") {
    @Test fun customers() = customers("")
    @Test fun counting() = countSheet()
}
