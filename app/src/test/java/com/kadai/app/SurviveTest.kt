package com.kadai.app

import android.graphics.Bitmap
import android.os.Looper
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.Product
import com.kadai.app.feature.edit.*
import com.kadai.app.feature.setup.SettingsVm
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Work that must come through a closed screen, a killed app or a hurried finger. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = KadaiApp::class)
class SurviveTest {
    private val app get() = ApplicationProvider.getApplicationContext<KadaiApp>()
    @Before fun main() = Dispatchers.setMain(UnconfinedTestDispatcher())
    @After fun close() { app.db.close(); Dispatchers.resetMain() }
    private fun <T> wait(block: suspend () -> T): T = runBlocking { withTimeout(10_000) { block() } }

    /** The app's own scope runs on the real main thread, which is this one. */
    private fun pumpUntil(ready: () -> Boolean) { val end = System.nanoTime() + 10_000_000_000; while (!ready() && System.nanoTime() < end) { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(5) } }

    private fun stocked(vararg names: String) = wait { names.map { n -> app.shop.saveProduct(Product(nameEn = n)).also { app.shop.addStock(it, 5_000); app.db.openHelper.writableDatabase.execSQL("UPDATE product SET countedAt = 1") } } }

    @Test fun `a second quick answer does not count the next item`() {
        stocked("Tea", "Salt")
        val vm = CountViewModel(app, SavedStateHandle())
        val items = wait { vm.ui.first { it.items != null } }.items!!.map { it.product.id }
        vm.answer(items[0], 4_000); vm.answer(items[0], 4_000)
        assertEquals(1, vm.ui.value.at); assertEquals(mapOf(items[0] to 4_000L), vm.ui.value.answers)
        vm.answer(items[1], 3_000); vm.answer(items[1], 3_000)
        assertEquals(2, vm.ui.value.at)
    }

    @Test fun `count answers come back when Android closed the app`() {
        stocked("Tea", "Salt")
        val saved = SavedStateHandle()
        val vm = CountViewModel(app, saved)
        val items = wait { vm.ui.first { it.items != null } }.items!!.map { it.product.id }
        vm.answer(items[0], 4_000)
        val again = CountViewModel(app, SavedStateHandle(saved.keys().associateWith { saved.get<Any>(it) }))
        val ui = wait { again.ui.first { it.items != null } }
        assertEquals(items, ui.items!!.map { it.product.id }); assertEquals(1, ui.at); assertEquals(mapOf(items[0] to 4_000L), ui.answers)
    }

    @Test fun `the name is looked up once although the owner types meanwhile`() {
        var asked = 0
        val reply = CompletableDeferred<Suggestion>()
        val vm = EditViewModel(app, SavedStateHandle(), 0, "8901030865275", "") { asked++; reply.await() }
        wait { vm.ui.first { it.ready } }
        while (asked == 0) Thread.sleep(10)
        vm.set(vm.ui.value.draft.copy(price = "5")); reply.complete(Suggestion("Soap", "100 g"))
        assertEquals("Soap", wait { vm.ui.first { it.suggestion != null } }.suggestion!!.name)
        assertEquals(1, asked); assertEquals("5", vm.ui.value.draft.price)
    }

    @Test fun `saving a backup goes on after Settings is closed`() {
        val vm = SettingsVm(app)
        val started = CompletableDeferred<Unit>(); val go = CompletableDeferred<Unit>(); val done = CompletableDeferred<Long>()
        vm.backUp(app.scope, { done.completeExceptionally(AssertionError("failed")) }) { started.complete(Unit); go.await(); done.complete(it.length()) }
        pumpUntil { started.isCompleted }
        ViewModelStore().apply { put("vm", vm) }.clear()
        var refused = false
        SettingsVm(app).backUp(app.scope, { refused = true }) { }
        assertTrue("one at a time", refused)
        go.complete(Unit)
        pumpUntil { done.isCompleted }
        assertTrue(wait { done.await() } > 0)
    }

    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    fun `a big camera picture is made small before reading its barcode`() {
        val file = File(app.cacheDir, "big.jpg")
        file.outputStream().use { Bitmap.createBitmap(4000, 3000, Bitmap.Config.RGB_565).compress(Bitmap.CompressFormat.JPEG, 50, it) }
        val small = forCode(file)!!
        assertEquals(2000 to 1500, small.width to small.height)
    }
}
