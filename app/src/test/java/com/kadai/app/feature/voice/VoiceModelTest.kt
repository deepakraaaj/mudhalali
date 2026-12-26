package com.kadai.app.feature.voice

import android.os.Parcel
import androidx.lifecycle.SavedStateHandle
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.AppDb
import com.kadai.app.data.Pack
import com.kadai.app.data.PackKind
import com.kadai.app.data.Party
import com.kadai.app.data.PartyKind
import com.kadai.app.data.PayMode
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.data.Shop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/** From heard words to what lands in the shop's books. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class VoiceModelTest {
    private lateinit var db: AppDb
    private lateinit var shop: Shop
    private lateinit var model: VoiceModel

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries().build()
        shop = Shop(db)
        model = VoiceModel(shop, CoroutineScope(Dispatchers.Unconfined))
    }

    @After fun close() = db.close()

    private suspend fun card(text: String) = (model.answer(listOf(text)) as VoiceState.Card).draft
    private suspend fun stock(id: Long) = shop.product(id).first()!!.stockMilli
    private suspend fun owes(id: Long) = shop.party(id).first()!!.balancePaise

    @Test fun `credit by voice reaches the book only on confirm, and undo takes it back`() = runTest {
        val milk = shop.saveProduct(Product(nameEn = "Milk", nameTa = "பால்", pricePaise = 2800)); shop.addStock(milk, 10_000)
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi", limitPaise = 5000))
        val d = card("ரவி ரெண்டு பால் கடன்")
        assertNull(d.missing); assertEquals(5600L, d.balanceAfter); assertTrue(d.overLimit)
        assertEquals("nothing saved yet", 10_000L, stock(milk))
        val (_, undo) = model.write(d)
        assertEquals(8_000L, stock(milk)); assertEquals(5600L, owes(ravi))
        undo!!()
        assertEquals(10_000L, stock(milk)); assertEquals(0L, owes(ravi))
    }

    @Test fun `four by voice cost what the four for seven poster says`() = runTest {
        val id = shop.saveProduct(Product(nameEn = "Biscuit", nameTa = "பிஸ்கட்", pricePaise = 200)); shop.addStock(id, 10_000)
        shop.startOffer(id, 175, shop.today() + 5)
        assertEquals(700L, card("4 பிஸ்கட் வித்தது").paise)
        assertEquals(900L, card("5 பிஸ்கட் வித்தது").paise)
        assertEquals(600L, card("3 பிஸ்கட் வித்தது").paise)
        assertEquals("a corrected quantity too", 900L, card("3 பிஸ்கட் வித்தது").withAmount(Amount(5_000)).paise)
    }

    @Test fun `someone new is asked about, then added with the sale`() = runTest {
        val milk = shop.saveProduct(Product(nameEn = "Milk", nameTa = "பால்", pricePaise = 2800))
        val d = card("குமாருக்கு 2 பால் கடன்")
        assertEquals(Part.PERSON, d.missing); assertEquals("குமார்", d.personWords); assertEquals(milk, d.item!!.id)
        model.write(d.withNewPerson(d.personWords))
        assertEquals(listOf("குமார்" to 5600L), shop.people(PartyKind.CUSTOMER).first().map { it.name to it.balancePaise })
    }

    @Test fun `a saram sells sixteen at the saram price, and part of a kilo in whole rupees`() = runTest {
        val id = shop.saveProduct(Product(nameEn = "Clinic Plus shampoo", nameTa = "ஷாம்பு", pricePaise = 100), listOf(Pack(0, 0, PackKind.SARAM, 16_000, 1500)))
        shop.addStock(id, 40_000)
        val d = card("ஒரு சரம் ஷாம்பு")
        assertEquals(1500L, d.paise)
        model.write(d)
        assertEquals(24_000L, stock(id)); assertEquals(1500L, shop.day(shop.today()).first().result.total)
        shop.saveProduct(Product(nameEn = "Sugar", unit = SellUnit.KG, pricePaise = 4500))
        assertEquals(1100L, card("கால் கிலோ சர்க்கரை").paise)
    }

    @Test fun `stock in keeps the cost of one kilo and can be undone`() = runTest {
        val id = shop.saveProduct(Product(nameEn = "Sugar", nameTa = "சர்க்கரை", unit = SellUnit.KG, pricePaise = 4800)); shop.addStock(id, 3_000)
        val (after, undo) = model.write(card("10 kilo sugar came 450 rupees"))
        assertTrue(after is VoiceState.Stocked)
        assertEquals(13_000L, stock(id)); assertEquals(4500L, shop.product(id).first()!!.costPaise)
        undo!!()
        assertEquals(3_000L, stock(id))
    }

    @Test fun `payments, suppliers, expenses and asks`() = runTest {
        val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"), openingPaise = 80_000)
        val agency = shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Sri Agency"), openingPaise = 300_000)
        val (_, undo) = model.write(card("Ravi gave 500"))
        assertEquals(30_000L, owes(ravi)); undo!!(); assertEquals(80_000L, owes(ravi))
        model.write(card("paid agency 2000"))
        assertEquals(100_000L, owes(agency))
        val (_, noTea) = model.write(card("டீ செலவு 50"))
        assertEquals(5_000L, shop.moneyOn(shop.today()).first().single().amountPaise); noTea!!(); assertTrue(shop.moneyOn(shop.today()).first().isEmpty())
        model.write(card("Bru coffee asked")); val (_, again) = model.write(card("Bru coffee asked"))
        assertEquals(2, shop.asks().first().single().count); assertNull("would lose the first customer", again)
        assertEquals("which way is not guessed", Part.BACK, card("Ravi 200").missing)
        assertEquals(agency, (model.answer(listOf("agency balance")) as VoiceState.OwedAnswer).person!!.id)
    }

    @Test fun `brands are found across scripts, and corrections and offers set the price`() = runTest {
        val bru = shop.saveProduct(Product(nameEn = "Bru Instant", pricePaise = 1000)); shop.saveProduct(Product(nameEn = "Brush", pricePaise = 3000))
        assertEquals(bru, (model.answer(listOf("ப்ரூ விலை")) as VoiceState.ItemAnswer).item!!.id)
        assertEquals(listOf(bru), model.search("ப்ரூ").map { it.id })
        val d = card("2 bru sold 15 rupees")
        assertEquals(1500L, d.paise); assertEquals(3000L, d.withAmount(Amount(3000)).paise)
        assertEquals(Part.PERSON, d.copy(mode = PayMode.CREDIT).missing)
        shop.startOffer(bru, 800, shop.today() + 3)
        assertEquals(1600L, card("2 bru sold").paise)
        val lost = model.answer(listOf("lassi price")) as VoiceState.ItemAnswer
        assertNull(lost.item); assertEquals("Lassi", lost.words)
    }

    @Test fun `undoing a stock in puts back a buying cost that was typed in, and no cost when there was none`() = runTest {
        val sugar = shop.saveProduct(Product(nameEn = "Sugar", unit = SellUnit.KG, pricePaise = 4800, costPaise = 4000))
        val salt = shop.saveProduct(Product(nameEn = "Salt", pricePaise = 2000)); shop.addStock(salt, 3_000)
        val (_, undoSugar) = model.write(card("10 kilo sugar came 4500 rupees")); val (_, undoSalt) = model.write(card("10 salt came 5000 rupees"))
        assertEquals(45_000L, shop.product(sugar).first()!!.costPaise)
        undoSugar!!(); undoSalt!!()
        assertEquals(4000L, shop.product(sugar).first()!!.costPaise); assertNull(shop.product(salt).first()!!.costPaise)
        assertEquals(0L, stock(sugar)); assertEquals(3_000L, stock(salt))
    }

    @Test fun `tapping save again while the saved card fades out writes nothing more`() = runTest {
        val saves = SupervisorJob()
        val model = VoiceModel(shop, CoroutineScope(saves + Dispatchers.Unconfined))
        shop.saveProduct(Product(nameEn = "Milk", pricePaise = 2800)); val ravi = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"))
        val d = card("Ravi 2 milk credit")
        var saved = 0
        model.change(d)
        repeat(2) { model.save(d, { saved++ }, {}); saves.children.forEach { it.join() } }
        assertEquals(1, saved); assertEquals(5600L, owes(ravi))
        model.change(d); model.save(d, { saved++ }, {}); saves.children.forEach { it.join() }
        assertEquals("the same card said again is a new sale", 11_200L, owes(ravi))
    }

    @Test fun `one sentence in a shop of thousands of items takes a few searches and finds the same item`() = runTest {
        val searches = AtomicInteger()
        val big = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDb::class.java).allowMainThreadQueries()
            .setQueryCallback({ sql, _ -> if ("instr(" in sql) searches.incrementAndGet() }, { it.run() }).build()
        try {
            val shop = Shop(big)
            val (bru, kumaran) = big.withTransaction {
                repeat(4000) { shop.saveProduct(Product(nameEn = "Thing $it", nameTa = "பொருள் $it", pricePaise = 500)) }
                shop.saveProduct(Product(nameEn = "Bru Instant", pricePaise = 1000)) to shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Kumaran"))
            }
            val d = (VoiceModel(shop, this).answer(listOf("குமரனுக்கு 2 ப்ரூ கடன்", "குமரன் 2 ப்ரூ கடன்")) as VoiceState.Card).draft
            assertEquals(bru, d.item!!.id); assertEquals(kumaran, d.person!!.id)
            assertEquals("the names, then the spellings", 2, searches.get())
        } finally { big.close() }
    }

    @Test fun `a word that is both in a customer's name and an item is still looked up`() = runTest {
        val milk = shop.saveProduct(Product(nameEn = "Milk", nameTa = "பால்", pricePaise = 2800))
        val kumar = shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "பால் குமார்"))
        val d = card("பால் குமாருக்கு 2 பால் கடன்")
        assertEquals(milk, d.item!!.id); assertEquals(kumar, d.person!!.id)
    }

    /** What a new screen gets after Android closed the app: only what was in the saved state. */
    private suspend fun afterKill(open: VoiceState): VoiceState {
        val saved = SavedStateHandle()
        val before = VoiceModel(shop, CoroutineScope(Dispatchers.Unconfined), saved)
        if (open is VoiceState.Card) before.change(open.draft)
        val parcel = Parcel.obtain().apply { writeBundle(saved.savedStateProvider().saveState()); setDataPosition(0) }
        val bundle = parcel.readBundle(javaClass.classLoader)!!
        val after = VoiceModel(shop, CoroutineScope(Dispatchers.Unconfined), SavedStateHandle.createHandle(bundle, null))
        return if (open is VoiceState.Card) after.state.first { it is VoiceState.Card } else after.state.value
    }

    @Test fun `an open card survives Android closing the app`() = runTest {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val id = shop.saveProduct(Product(nameEn = "Clinic Plus shampoo", nameTa = "ஷாம்பு", pricePaise = 100), listOf(Pack(0, 0, PackKind.SARAM, 16_000, 1500)))
            shop.saveProduct(Product(nameEn = "Sugar", unit = SellUnit.KG, pricePaise = 4800))
            shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi")); shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi")); shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Sri Agency"))
            val cards = listOf("2 saram shampoo UPI", "குமாருக்கு 2 ஷாம்பு கடன்", "Ravi 500", "agency 2000", "10 kilo sugar came 450 rupees", "டீ செலவு 50", "Bru coffee asked").map { card(it) }
            for (d in cards + cards[1].withNewPerson("குமார்") + cards[0].copy(typedPaise = 2500)) assertEquals(VoiceState.Card(d), afterKill(VoiceState.Card(d)))
            assertEquals(VoiceState.Ready, afterKill(VoiceState.Ready))
            shop.archiveProduct(id)
            assertEquals("asked again when the item is gone", Part.ITEM, (afterKill(VoiceState.Card(cards[0])) as VoiceState.Card).draft.missing)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `what the shop owes is not spoken while the PIN is on`() {
        val words = ApplicationProvider.getApplicationContext<android.app.Application>().resources
        fun say(kind: PartyKind, paise: Long, shown: Boolean) = words.aloud(VoiceState.OwedAnswer("", "", Party(1, kind, "Raja", balancePaise = paise), emptyList()), "en", shown)
        for (paise in listOf(5000L, 0, -5000)) { assertNull(say(PartyKind.SUPPLIER, paise, false)); assertNotNull(say(PartyKind.SUPPLIER, paise, true)); assertNotNull(say(PartyKind.CUSTOMER, paise, false)) }
    }
}
