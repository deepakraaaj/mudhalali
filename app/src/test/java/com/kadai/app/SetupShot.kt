package com.kadai.app

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.kadai.app.data.PackShape
import com.kadai.app.data.Product
import com.kadai.app.data.SellUnit
import com.kadai.app.feature.setup.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "ta-$SMALL_PHONE")
class SetupShot {
    @get:Rule val phone = createAndroidComposeRule<ComponentActivity>()
    private val items by lazy { phone.activity.readStarter() }
    private val lang get() = phone.activity.resources.configuration.locales[0].language

    private fun picture(name: String, content: @Composable () -> Unit) { phone.show(content); phone.photos(); phone.shot("setup_${name}_$lang") }

    private fun welcome(step: Int, name: String = "") = picture("welcome$step") { WelcomeScreen(step, lang, name, {}, {}, {}, {}, {}, {}) }
    private fun pick(name: String, state: PickState) = picture(name) { PickScreen(state, lang, {}, {}, {}, {}, {}, {}, {}, {}) }
    private fun settings(name: String, state: SettingsState) = picture(name) { SettingsScreen(state.copy(language = lang), {}, {}, {}, {}, {}, {}, {}, {}, {}, {}) }
    private fun restore(name: String, state: RestoreState) = picture(name) { RestoreScreen(state, {}, {}, {}, {}) }

    @Test fun welcome0() = welcome(0)
    @Test fun welcome1empty() = picture("welcome1_empty") { WelcomeScreen(1, lang, "", {}, {}, {}, {}, {}, {}) }
    @Test @Config(qualifiers = "ta-w360dp-h400dp-xhdpi") fun welcome1keyboard() = picture("welcome1_keyboard") { WelcomeScreen(1, lang, "ஸ்ரீ முருகன்", {}, {}, {}, {}, {}, {}) }
    @Test fun welcome1() = welcome(1, "ஸ்ரீ முருகன் மளிகைக் கடை")
    @Test fun welcome2() = welcome(2, "ஸ்ரீ முருகன் மளிகைக் கடை")
    @Test @Config(qualifiers = SMALL_PHONE) fun welcome0en() = welcome(0)
    @Test @Config(qualifiers = SMALL_PHONE) fun welcome2en() = welcome(2, "Sri Murugan Stores")

    @Test fun pick() = pick("pick", PickState(items, setOf(0, 2, 4, 40, 41), setOf(5), unpriced = 37))
    @Test @Config(qualifiers = SMALL_PHONE) fun pickEn() = pick("pick", PickState(items, setOf(0, 2, 4), setOf(5), unpriced = 37))
    @Test fun pickLong() = pick("pick_long", PickState(items, items.indices.filter { items[it].aisle == Aisle.CLEAN }.toSet(), emptySet(), Aisle.CLEAN))
    @Test fun pickSachets() = pick("pick_search", PickState(items, emptySet(), emptySet(), search = "சின்ன பாக்கெட்"))
    @Test fun pickNone() = pick("pick_none", PickState(items, search = "xyz"))
    @Test fun picked() = picture("picked") { PickedScreen(42, listOf(ShownPack(PackShape.SACK, "ponni_boiled"), ShownPack(PackShape.TIN, "gold_winner"), ShownPack(PackShape.BAG, "toor_dal"), ShownPack(PackShape.BAG, "tata_salt"), ShownPack(PackShape.BAG, "aachi_sambar"), ShownPack(PackShape.BAG, "sugar")), true, {}, {}, {}) }

    private fun price(name: String, item: Product, typed: String) = picture(name) { PriceScreen(PriceState(List(42) { item }, 12, typed), lang, {}, {}, {}, {}) }
    @Test fun price() = price("price", Product(nameEn = "Ponni boiled rice", nameTa = "பொன்னி புழுங்கல் அரிசி", unit = SellUnit.KG, shape = PackShape.SACK, color = 0x8A6D3B, picture = "ponni_boiled"), "58.5")
    @Test fun priceLong() = price("price_long", Product(nameEn = "Wood pressed coconut oil", nameTa = "மரச்செக்கு தேங்காய் எண்ணெய்", sizeLabel = "1 litre", shape = PackShape.BOTTLE, color = 0x4F7F88), "")
    @Test fun priceOver() = picture("price_over") { PriceScreen(PriceState(listOf(Product(nameEn = "x")), 1), lang, {}, {}, {}, {}) }

    @Test fun settings() = settings("settings", SettingsState("ஸ்ரீ முருகன் மளிகைக் கடை", hasPin = true, daysSinceBackup = 12, unpriced = 37))
    @Test @Config(qualifiers = "ta-w360dp-h1400dp-xhdpi") fun settingsAll() = settings("settings_all", SettingsState("", daysSinceBackup = null, unpriced = 37))
    @Test @Config(qualifiers = SMALL_PHONE) fun settingsEn() = settings("settings", SettingsState("Sri Murugan Stores", daysSinceBackup = 0))
    @Test fun about() = picture("about") { AboutScreen {} }

    @Test fun pinNew() = picture("pin_new") { PinScreen(PinFlow(PinTask.SET, PinStep.NEW), false, {}, {}) {} }
    @Test @Config(qualifiers = "ta-w360dp-h592dp-xhdpi") fun priceShort() = picture("price_short") { PriceScreen(PriceState(List(42) { Product(nameEn = "x", nameTa = "பொன்னி புழுங்கல் அரிசி", unit = SellUnit.KG, picture = "ponni_boiled") }, 12, "58"), lang, {}, {}, {}, {}) }
    @Test fun pinOld() = picture("pin_old") { PinScreen(PinFlow(PinTask.CHANGE, PinStep.OLD), false, {}, {}) {} }
    @Test fun pinNoLock() = picture("pin_no_lock") { PinScreen(PinFlow(PinTask.CHANGE, PinStep.OLD, problem = PinProblem.WRONG), true, {}, {}) {} }
    @Test fun pinWait() = picture("pin_wait") { PinScreen(PinFlow(PinTask.CHANGE, PinStep.OLD, problem = PinProblem.WRONG), false, {}, {}, 28) {} }
    @Test fun moneyLockWait() {
        val prefs = phone.activity.kadai.prefs
        prefs.setPin("1234"); repeat(6) { prefs.tryPin("0000", android.os.SystemClock.elapsedRealtime() + it * 40_000L) }
        picture("lock_wait") { com.kadai.app.ui.MoneyLock { } }
        prefs.setPin(null)
    }
    @Test fun pinDifferent() = picture("pin_different") { PinScreen(PinFlow(PinTask.SET, PinStep.NEW, problem = PinProblem.DIFFERENT), false, {}, {}) {} }

    private val coming = ShopCounts(412, 63, 48_250_00, 9, 2210)
    @Test fun restoreChoose() = restore("restore_choose", RestoreState.Choose)
    @Test fun restoreReady() = restore("restore_ready", RestoreState.Ready("ஸ்ரீ முருகன் மளிகைக் கடை", 1_766_600_000_000, coming, ShopCounts(12, 2, 350_00, 0, 4)))
    @Test fun restoreFresh() = restore("restore_fresh", RestoreState.Ready("", 1_766_600_000_000, coming, ShopCounts(0, 0, 0, 0, 0)))
    @Test fun restoreBad() = restore("restore_bad", RestoreState.Bad(BadBackup.TOO_NEW))
}
