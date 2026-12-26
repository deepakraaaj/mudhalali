package com.kadai.app.feature.voice

import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UnderstandTest {
    private var next = 1L
    private fun item(en: String, ta: String = "", price: Long = 1000, unit: SellUnit = SellUnit.PIECE, size: String = "") =
        Product(next++, nameEn = en, nameTa = ta, pricePaise = price, unit = unit, sizeLabel = size, stockMilli = 5000)

    private val milk = item("Milk", "பால்", 2800, size = "500 ml")
    private val shampoo = item("Shampoo", "ஷாம்பு", 100)
    private val sugar = item("Sugar", "சர்க்கரை", 4500, SellUnit.KG)
    private val candy = item("Sugar candy", "கற்கண்டு", 9000, SellUnit.KG)
    private val dalLoose = item("Toor dal", "துவரம் பருப்பு", 16000, SellUnit.KG)
    private val dalPacket = item("Toor dal", "துவரம் பருப்பு", 8500, size = "500 g")
    private val egg = item("Egg", "முட்டை", 600)
    private val biscuit = item("Marie biscuit", "மேரி பிஸ்கட்", 1000)
    private val rice = item("Ponni rice", "பொன்னி அரிசி", 6000, SellUnit.KG)
    private val oil = item("Sunflower oil", "சூரியகாந்தி எண்ணெய்", 14000, size = "1 litre")
    private val bru = item("Bru coffee", price = 500)
    private val fiveStar = item("5 Star chocolate", price = 1000)
    private val rava = item("Rava", "ரவை", 5000, SellUnit.KG)
    private val clinic = item("Clinic Plus shampoo", price = 200)
    private val horlicks = item("Horlicks", "ஹார்லிக்ஸ்", 28000, size = "500 g")
    private val goods = listOf(milk, shampoo, sugar, candy, dalLoose, dalPacket, egg, biscuit, rice, oil, bru, fiveStar, rava, clinic, horlicks)

    private val saram = Pack(1, shampoo.id, PackKind.SARAM, 16_000, 1500)
    private val sack = Pack(2, rice.id, PackKind.SACK, 25_000, 140_000)

    private fun person(id: Long, name: String, kind: PartyKind = PartyKind.CUSTOMER) = Party(id, kind, name)
    private val ravi = person(1, "Ravi")
    private val murugan = person(2, "முருகன்")
    private val lakshmi = person(3, "Lakshmi")
    private val anju = person(4, "Anju")
    private val raja = person(5, "Raja")
    private val agency = person(6, "Sri Agency", PartyKind.SUPPLIER)
    private val people = listOf(ravi, murugan, lakshmi, anju, raja, agency)

    private fun hear(vararg text: String, who: List<Party> = people, what: List<Product> = goods) = understand(text.toList(), what, who)

    private fun packs(p: Product) = listOf(saram, sack).filter { it.productId == p.id }

    /** Checks who, what, smallest-unit quantity, money and how paid, the way the card will show them. */
    private fun sale(text: String, item: Product, qty: Long?, total: Long?, who: Party? = null, mode: PayMode = if (who == null) PayMode.CASH else PayMode.CREDIT) {
        val h = hear(text) as? Heard.Sale ?: error("$text -> ${hear(text)}")
        assertEquals(text, item, h.item.sure)
        assertEquals(text, who, h.person?.sure)
        val amount = amountOf(item, packs(item), h.count, h.weight, h.paise, selling = true)
        assertEquals(text, qty, amount?.qtyMilli)
        assertEquals(text, total, saidTotal(item, amount, h.paise) ?: amount?.let { priceFor(item, it) })
        assertEquals(text, mode, h.mode)
    }

    private fun money(text: String, who: Party?, paise: Long?, back: Boolean?) {
        val h = hear(text) as? Heard.PersonMoney ?: error("$text -> ${hear(text)}")
        assertEquals(text, who, h.person?.sure); assertEquals(text, paise, h.paise); assertEquals(text, back, h.back)
    }

    private fun came(text: String, item: Product, qty: Long?, cost: Long?) {
        val h = hear(text) as? Heard.StockIn ?: error("$text -> ${hear(text)}")
        assertEquals(text, item, h.item.sure)
        assertEquals(text, qty, amountOf(item, packs(item), h.count, h.weight, null, selling = false)?.qtyMilli)
        assertEquals(text, cost, h.costPaise)
    }

    @Test fun `goods on credit`() {
        sale("Ravi 2 milk credit", milk, 2000, 5600, ravi)
        sale("ரவி ரெண்டு பால் கடன்", milk, 2000, 5600, ravi)
        sale("ravi rendu paal kadan", milk, 2000, 5600, ravi)
        sale("ரவி 2 மில்க் கிரெடிட்", milk, 2000, 5600, ravi)
        sale("ரவிக்கு ரெண்டு பால் கொடுத்தேன்", milk, 2000, 5600, ravi)
        sale("முருகனுக்கு அரை கிலோ சர்க்கரை கடன்", sugar, 500, 2300, murugan)
        sale("Murugan half kilo sugar credit", sugar, 500, 2300, murugan)
        sale("gave 2 milk to Ravi", milk, 2000, 5600, ravi)
        sale("Ravi 2 milk", milk, 2000, 5600, ravi)
        sale("ரவி 2 பால் வாங்கினார்", milk, 2000, 5600, ravi)
        sale("Anju 2 milk credit", milk, 2000, 5600, anju)
        sale("Ravi 2 milk cash", milk, 2000, 5600, ravi, PayMode.CASH)
    }

    @Test fun `plain sales`() {
        sale("sold 3 shampoo", shampoo, 3000, 300)
        sale("மூணு ஷாம்பு வித்தாச்சு", shampoo, 3000, 300)
        sale("moonu shampoo vithachu", shampoo, 3000, 300)
        sale("one saram shampoo", shampoo, 16_000, 1500)
        sale("ஒரு சரம் ஷாம்பு", shampoo, 16_000, 1500)
        sale("saram shampoo", shampoo, 16_000, 1500)
        sale("half saram shampoo", shampoo, 8_000, 800)
        sale("ஒரு டஜன் முட்டை", egg, 12_000, 7200)
        sale("half dozen egg", egg, 6_000, 3600)
        sale("2 முட்டை வித்தாச்சு", egg, 2_000, 1200)
        sale("ஒரு மூட்டை பொன்னி அரிசி", rice, 25_000, 140_000)
        sale("egg sold gpay", egg, 1_000, 600, mode = PayMode.UPI)
        sale("2 packet milk", milk, 2_000, 5600)
        sale("₹20 sugar", sugar, 444, 2000)
        sale("2 milk 60", milk, 2_000, 6000)
    }

    @Test fun `loose goods by weight and by money`() {
        sale("half kilo sugar", sugar, 500, 2300)
        sale("half a kilo of sugar", sugar, 500, 2300)
        sale("அரை கிலோ சர்க்கரை", sugar, 500, 2300)
        sale("ஒரு அரை கிலோ சர்க்கரை", sugar, 500, 2300)
        sale("அரைக்கிலோ சர்க்கரை", sugar, 500, 2300)
        sale("arai kilo sakkarai", sugar, 500, 2300)
        sale("கால் கிலோ சீனி", sugar, 250, 1100)
        sale("முக்கால் கிலோ சர்க்கரை", sugar, 750, 3400)
        sale("ஒன்றரை கிலோ சர்க்கரை", sugar, 1500, 6800)
        sale("ஒன்னரை கிலோ சர்க்கரை", sugar, 1500, 6800)
        sale("one and a half kilo sugar", sugar, 1500, 6800)
        sale("1 1/2 kg sugar", sugar, 1500, 6800)
        sale("ரெண்டே கால் கிலோ சர்க்கரை", sugar, 2250, 10100)
        sale("250 gram toor dal", dalLoose, 250, 4000)
        sale("இருநூறு கிராம் சர்க்கரை", sugar, 200, 900)
        sale("20 rupees worth sugar", sugar, 444, 2000)
        sale("இருபது ரூபாய்க்கு சர்க்கரை", sugar, 444, 2000)
        sale("௨ கிலோ சர்க்கரை", sugar, 2000, 9000)
    }

    @Test fun `a weight or price picks the packet that carries it`() {
        sale("500 gram toor dal", dalPacket, 1000, 8500)
        sale("2 500 gram toor dal", dalPacket, 2000, 17000)
        sale("2 litre sunflower oil", oil, 2000, 28000)
        sale("half litre milk", milk, 1000, 2800)
        sale("250 ml milk", milk, null, null)
        sale("பத்து ரூபா மேரி பிஸ்கட் ரெண்டு", biscuit, 2000, 2000)
        sale("30 rupees marie biscuit", biscuit, 3000, 3000)
        sale("2 five star chocolate".replace("five", "5"), fiveStar, 2000, 2000)
        sale("5 star chocolate", fiveStar, 1000, 1000)
        sale("2 horlicks 500", horlicks, 2000, 56000)
    }

    @Test fun `money with a person`() {
        money("Ravi gave 500", ravi, 50_000, true)
        money("ரவி 500 கொடுத்தார்", ravi, 50_000, true)
        money("ரவி ஐநூறு ரூபாய் குடுத்தாரு", ravi, 50_000, true)
        money("ravi 500 kuduthaan", ravi, 50_000, true)
        money("Ravi paid ₹1,250.50", ravi, 125_050, true)
        money("got 500 from Ravi", ravi, 50_000, true)
        money("ரவிகிட்ட 500 வாங்கினேன்", ravi, 50_000, true)
        money("Ravi 200 credit", ravi, 20_000, false)
        money("ரவி 200 கடன்", ravi, 20_000, false)
        money("ரவிக்கு இருநூறு கடன்", ravi, 20_000, false)
        money("ரவிக்கு 200 கொடுத்தேன்", ravi, 20_000, false)
        money("gave Ravi 200", ravi, 20_000, false)
        money("Ravi 200", ravi, 20_000, null)
        money("லட்சுமி நூத்தி இருபது ரூபாய் கடன்", null, 12_000, false)
        money("paid agency 2000", agency, 200_000, true)
        money("ஏஜென்சிக்கு 2000 கொடுத்தேன்", agency, 200_000, true)
        money("agency 2000 credit", agency, 200_000, false)
    }

    @Test fun `stock coming in`() {
        came("10 kilo sugar came 450 rupees", sugar, 10_000, 45_000)
        came("10 kilo sugar came 450", sugar, 10_000, 45_000)
        came("பத்து கிலோ சர்க்கரை வந்தது", sugar, 10_000, null)
        came("ரெண்டு சரம் ஷாம்பு வந்துச்சு", shampoo, 32_000, null)
        came("2 மூட்டை பொன்னி அரிசி வந்தது 2800 ரூபாய்", rice, 50_000, 280_000)
        came("milk came 40", milk, 40_000, null)
        came("sugar came", sugar, null, null)
        came("bought 20 milk 500 rupees", milk, 20_000, 50_000)
    }

    @Test fun questions() {
        for (t in listOf("sugar price?", "சர்க்கரை விலை என்ன", "sugar rate evlo", "how much is sugar", "சர்க்கரை கிலோ எவ்வளவு")) {
            assertEquals(t, sugar, (hear(t) as Heard.PriceOf).item.sure)
        }
        for (t in listOf("is milk there?", "பால் இருக்கா", "paal irukka", "milk stock", "how much milk is left")) {
            assertEquals(t, milk, (hear(t) as Heard.StockOf).item.sure)
        }
        for (t in listOf("how much does Ravi owe?", "ரவி எவ்வளவு கடன்", "ரவி கடன் எவ்ளோ", "ravi balance", "ரவி பாக்கி எவ்வளவு")) {
            assertEquals(t, ravi, (hear(t) as Heard.OwedBy).person.sure)
        }
        for (t in listOf("how was today?", "இன்னைக்கு எப்படி", "today sales", "இன்னைக்கு வியாபாரம் எவ்வளவு", "இன்று மொத்தம் எவ்வளவு")) assertEquals(t, Heard.Today, hear(t))
    }

    @Test fun `expenses and things asked for`() {
        assertEquals(Heard.Expense(5_000, "Tea", PayMode.CASH), hear("tea 50 rupees expense"))
        assertEquals(Heard.Expense(5_000, "டீ", PayMode.CASH), hear("டீ செலவு 50"))
        assertEquals(Heard.Expense(500_000, "வாடகை", PayMode.CASH), hear("வாடகை ஐயாயிரம்"))
        assertEquals(Heard.Expense(80_000, "Current Bill", PayMode.UPI), hear("current bill 800 gpay"))
        assertEquals(listOf("rent", "power", "wages", "other"), listOf("வாடகை", "Current Bill", "கூலி", "Tea").map(::expenseCategory))
        assertEquals(Heard.Asked("Bru coffee"), hear("Bru coffee asked"))
        assertEquals(Heard.Asked("ப்ரூ காபி"), hear("ப்ரூ காபி கேட்டாங்க"))
        assertEquals(Heard.Asked("Lassi"), hear("customer asked for lassi"))
    }

    @Test fun `asks instead of guessing between two`() {
        val kumar = person(7, "Ravi Kumar")
        val two = hear("Ravi 2 milk credit", who = people + kumar) as Heard.Sale
        assertNull(two.person!!.sure); assertEquals(listOf(ravi, kumar), two.person!!.options)
        assertEquals(kumar, (hear("Ravi Kumar 200 credit", who = people + kumar) as Heard.PersonMoney).person!!.sure)
        assertEquals("one letter off is asked, not assumed", listOf(raja), (hear("ராஜு 200 கடன்") as Heard.PersonMoney).person!!.let { assertNull(it.sure); it.options })
        val torn = hear("Ravi 200 credit", "Raja 200 credit") as Heard.PersonMoney
        assertNull(torn.person!!.sure); assertEquals(setOf(ravi, raja), torn.person!!.options.toSet())
        val big = item("Shampoo", "ஷாம்பு", 9000, size = "180 ml")
        val sizes = hear("2 shampoo", what = goods + big) as Heard.Sale
        assertNull(sizes.item.sure); assertEquals(setOf(shampoo, big), sizes.item.options.toSet())
        assertNull("bread is not milk", (hear("2 milk bread") as Heard.Sale).item.sure)
    }

    @Test fun `new people and items keep the words that were said`() {
        val new = hear("குமாருக்கு 2 பால் கடன்") as Heard.Sale
        assertEquals(Guess<Party>(null, emptyList(), "குமார்"), new.person); assertEquals(milk, new.item.sure)
        assertEquals("Kumar", (hear("kumar 2 milk credit") as Heard.Sale).person!!.words)
        assertEquals("Kumar", (hear("Kumar 200 credit") as Heard.PersonMoney).person!!.words)
        assertEquals("Kumar", (hear("Kumar gave 500") as Heard.PersonMoney).person!!.words)
        val lassi = hear("Ravi 2 lassi credit") as Heard.Sale
        assertEquals(Guess<Product>(null, emptyList(), "Lassi"), lassi.item); assertEquals(ravi, lassi.person!!.sure)
        assertEquals("Lassi", (hear("3 lassi") as Heard.Sale).item.words)
        assertNull((hear("2 milk credit") as Heard.Sale).person)
        assertEquals(PayMode.CREDIT, (hear("2 milk credit") as Heard.Sale).mode)
        assertEquals("Lassi", (hear("lassi price") as Heard.PriceOf).item.words)
    }

    @Test fun `names that look like other words`() {
        val geetha = person(8, "கீதா"); val balu = person(9, "Balu")
        assertEquals(geetha, (hear("Geetha 200 kadan", who = people + geetha) as Heard.PersonMoney).person!!.sure)
        assertEquals("Geetha", (hear("Geetha 200 kadan") as Heard.PersonMoney).person!!.words)
        assertEquals(balu, (hear("பாலு 200 கடன்", who = people + balu) as Heard.PersonMoney).person!!.sure)
        assertEquals("பாலு", (hear("பாலு 200 கடன்") as Heard.PersonMoney).person!!.words)
        assertEquals(ravi, (hear("ரவி அண்ணா 200 கடன்") as Heard.PersonMoney).person!!.sure)
        assertEquals("what it was for is kept", "டீ", (hear("ரவி டீ 10 ரூபாய் கடன்") as Heard.PersonMoney).note)
        assertEquals(rava, (hear("ரவை 1 கிலோ") as Heard.Sale).item.sure)
        assertNull((hear("ரவை 1 கிலோ") as Heard.Sale).person)
    }

    @Test fun `says so when it does not understand`() {
        for (t in listOf("", "hello", "வணக்கம்", "500", "credit", "asked")) assertEquals(t, Heard.NotUnderstood, hear(t))
        assertEquals(Heard.NotUnderstood, understand(emptyList(), goods, people))
        assertEquals("the second item must not vanish", Heard.OneAtATime, hear("Ravi 2 milk 3 shampoo credit"))
        assertEquals(Heard.OneAtATime, hear("ரெண்டு பால் மூணு முட்டை"))
        assertTrue("a later alternative that makes sense wins", hear("Ravi too melt credit", "Ravi 2 milk credit").let { it is Heard.Sale && it.item.sure == milk && it.person?.sure == ravi })
    }

    @Test fun `brand heard in Tamil letters`() {
        assertEquals(bru, (hear("ப்ரூ காபி விலை") as Heard.PriceOf).item.sure)
        assertTrue("bru" in searchRounds("ப்ரூ").last())
        assertTrue("milk" in searchRounds("பால்").first())
        assertTrue(mightBe("shampu", shampoo))
        assertEquals(listOf("milk"), nameWords(listOf("2 milk credit")))
        val book = listOf(Party(1, PartyKind.CUSTOMER, "Ravi"), Party(2, PartyKind.CUSTOMER, "Milk Kumar"))
        assertEquals("Ravi can only be Ravi", listOf("milk"), nameWords(listOf("Ravi 2 milk credit"), book))
        assertEquals("the second milk is not the man", listOf("milk"), nameWords(listOf("milk kumar 2 milk credit"), book))
        assertEquals("rava is not Ravi", listOf("rava"), nameWords(listOf("2 rava credit"), book))
    }

    @Test fun `every number up to a hundred`() {
        val tamil = mapOf(
            "பதினொன்று" to 11, "பன்னெண்டு" to 12, "பதினஞ்சு" to 15, "பத்தொம்பது" to 19, "இருபத்தி ஒன்று" to 21, "இருபத்தொன்று" to 21, "இருபத்திரண்டு" to 22, "இருபத்தி அஞ்சு" to 25,
            "முப்பத்தைந்து" to 35, "நாற்பத்தி ரெண்டு" to 42, "நாப்பத்தெட்டு" to 48, "ஐம்பத்தாறு" to 56, "அறுபத்தேழு" to 67, "எழுபத்தஞ்சு" to 75, "எண்பத்தி நாலு" to 84,
            "தொண்ணூற்றி ஒன்பது" to 99, "தொண்ணூற்றொன்பது" to 99, "நூறு" to 100, "nooru" to 100, "irupathi anju" to 25, "pathinanju" to 15, "twenty five" to 25, "ninety nine" to 99,
            "two hundred and fifty" to 250, "நூற்றைம்பது" to 150, "நூத்தி இருபது" to 120, "2 thousand" to 2000,
        )
        for ((t, n) in tamil) { val w = tokens(t); assertEquals(t, n * 1000L to w.size, readNumber(w, 0)) }
    }
}
