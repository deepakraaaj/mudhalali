package com.kadai.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.Product
import com.kadai.app.feature.edit.FindModel
import com.kadai.app.feature.edit.Picked
import com.kadai.app.feature.edit.copyAtMost
import com.kadai.app.feature.edit.isSecure
import com.kadai.app.feature.edit.keepPhoto
import com.kadai.app.feature.edit.loadPicture
import com.kadai.app.feature.edit.photoWords
import com.kadai.app.feature.edit.readPicked
import com.kadai.app.feature.edit.searchAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64

/** Everything about "Find photo" that does not need a real web page. */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = android.app.Application::class)
class FindPhotoTest {
    private val app = ApplicationProvider.getApplicationContext<android.app.Application>()
    /** The way evaluateJavascript hands a string back. */
    private fun js(text: String) = JSONObject.quote(text)
    private fun link(text: String) = (readPicked(js(text)) as? Picked.Link)?.address

    @Test fun `the search holds the item's own words and nothing else`() {
        assertEquals("Tata Sampann Toor dal 500 g", photoWords(Product(nameEn = "Toor dal", brand = "Tata Sampann", sizeLabel = "500 g")))
        assertEquals("a brand already in the name is not said twice", "India Gate Classic 1 kg", photoWords(Product(nameEn = "India Gate Classic", brand = "india gate", sizeLabel = "1 kg")))
        assertEquals("English finds more pictures", "Milk", photoWords(Product(nameEn = "Milk", nameTa = "பால்", barcode = "890", pricePaise = 100)))
        assertEquals("பால்", photoWords(Product(nameEn = "பால்", nameTa = "பால்")))
    }

    @Test fun `the address cannot be broken by what is in a name`() {
        assertEquals("https://www.google.com/search?tbm=isch&q=Salt+%26+pepper+%23+%3D100%25", searchAddress("Salt & pepper # =100%"))
        assertEquals("https://www.google.com/search?tbm=isch&q=%E0%AE%AA%E0%AE%BE%E0%AE%B2%E0%AF%8D", searchAddress("பால்"))
    }

    @Test fun `only secure pages open`() {
        assertTrue(isSecure("https://www.google.com/x")); assertTrue(isSecure("HTTPS://a.b"))
        for (bad in listOf("http://a.b", "intent://x#Intent;end", "file:///sdcard/x", "content://x", "javascript:alert(1)", "about:blank", "", null)) assertFalse("$bad", isSecure(bad))
    }

    @Test fun `a link is taken only when it is https and has a plain host`() {
        assertEquals("https://a.example/b.jpg?x=1", link("https://a.example/b.jpg?x=1"))
        for (bad in listOf("http://a.example/b.jpg", "file:///data/data/com.kadai.app/databases/kadai.db", "content://media/1", "blob:https://a.example/1", "javascript:1", "https://", "https:///x", "https://user:pw@a.example/x", "ftp://a.example/x", "", "x.jpg", "https://a.example/" + "x".repeat(9_000)))
            assertNull(bad.take(60), readPicked(js(bad)))
    }

    @Test fun `answers that are not one string are refused`() {
        for (bad in listOf(null, "null", "", "{}", "[\"https://a.example/x\"]", "12", "\"unfinished")) assertNull("$bad", readPicked(bad))
    }

    @Test fun `a picture written inside the page is read, other data is not`() {
        val bytes = byteArrayOf(1, 2, 3, -1)
        val text = Base64.getEncoder().encodeToString(bytes)
        assertArrayEquals(bytes, (readPicked(js("data:image/jpeg;base64,$text")) as Picked.Inside).bytes)
        for (bad in listOf("data:text/html;base64,$text", "data:image/png,plain", "data:image/png;base64,***", "data:image/png;base64,", "data:image/png;base64")) assertNull(bad, readPicked(js(bad)))
        assertNull("over 8 MB", readPicked(js("data:image/png;base64," + "A".repeat(12_000_000))))
    }

    @Test fun `reading stops at the size limit`() {
        val out = ByteArrayOutputStream()
        assertTrue(copyAtMost(ByteArray(100_000).inputStream(), out, 100_000)); assertEquals(100_000, out.size())
        assertFalse(copyAtMost(ByteArray(100_001).inputStream(), ByteArrayOutputStream(), 100_000))
    }

    private fun picture(w: Int, h: Int, color: Int = Color.RED): File = File.createTempFile("pic", ".png").apply {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); Canvas(b).drawColor(color)
        outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `a tall pack is fitted whole on white, a camera picture keeps its middle`() = runBlocking {
        val whole = BitmapFactory.decodeFile(keepPhoto(app, picture(300, 900), fit = true)!!)
        assertEquals(400 to 400, whole.width to whole.height)
        assertTrue("sides are white", Color.green(whole.getPixel(20, 200)) > 240)
        assertTrue("the pack reaches near the top", Color.green(whole.getPixel(200, 20)) < 60 && Color.green(whole.getPixel(200, 380)) < 60)
        val middle = BitmapFactory.decodeFile(keepPhoto(app, picture(300, 900))!!)
        assertEquals(300 to 300, middle.width to middle.height)
        assertTrue(Color.green(middle.getPixel(5, 5)) < 60)
    }

    @Test fun `see-through pictures stand on white, not black`() = runBlocking {
        val b = BitmapFactory.decodeFile(keepPhoto(app, picture(500, 500, Color.TRANSPARENT), fit = true)!!)
        assertTrue(Color.red(b.getPixel(200, 200)) > 240)
    }

    @Test fun `what is not a picture, or too tiny, is refused and thrown away`() = runBlocking {
        val junk = File.createTempFile("pic", "").apply { writeText("<html>") }
        assertNull(keepPhoto(app, junk, fit = true)); assertFalse(junk.exists())
        assertNull(keepPhoto(app, picture(20, 20), fit = true))
        assertNotNull("very long is fine", keepPhoto(app, picture(4000, 60), fit = true))
    }

    @Test fun `one press loads one picture, and choosing again throws it away`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            var loads = 0
            val model = FindModel(app, SavedStateHandle()) { p, _, file -> loads++; assertTrue(p is Picked.Link); picture(500, 500).copyTo(file, true); true }
            model.take(js("http://no"), ""); assertEquals(0, loads); assertEquals(R.string.edit_find_none, model.ui.value.problem)
            model.take(js("https://a.example/x.png"), "")
            val got = withTimeout(5_000) { model.ui.first { it.got != null } }
            assertEquals(1, loads); assertNull(got.problem); assertTrue(File(got.got!!).exists())
            model.again(); assertNull(model.ui.value.got); assertFalse(File(got.got!!).exists())
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `a failed load says so`() = runBlocking {
        Dispatchers.setMain(Dispatchers.Unconfined)
        try {
            val model = FindModel(app, SavedStateHandle()) { _, _, _ -> false }
            model.take(js("https://a.example/x.png"), "")
            assertEquals(R.string.edit_find_failed, withTimeout(5_000) { model.ui.first { it.problem != null } }.problem)
            assertFalse(model.ui.value.busy)
        } finally { Dispatchers.resetMain() }
    }

    @Test fun `a picture inside the page needs no network`() = runBlocking {
        val file = File.createTempFile("pic", "")
        assertTrue(loadPicture(Picked.Inside(byteArrayOf(1, 2)), "", file)); assertArrayEquals(byteArrayOf(1, 2), file.readBytes())
    }
}
