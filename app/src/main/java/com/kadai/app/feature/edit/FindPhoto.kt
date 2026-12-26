package com.kadai.app.feature.edit

import android.content.Context
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kadai.app.R
import com.kadai.app.data.Product
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONTokener
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.MalformedURLException
import java.net.URL
import java.net.URLEncoder
import java.util.Base64

private const val MOST_BYTES = 8 * 1024 * 1024
private const val MOST_ADDRESS = 8_000
private const val LONGEST_WAIT = 30_000_000_000

/** What is sent to Google: the item's own words. English finds more pictures, so it goes first. */
fun photoWords(p: Product): String {
    val brand = p.brand.trim()
    return cleanText(listOf(if (p.nameEn.contains(brand, ignoreCase = true)) "" else brand, p.nameEn, p.sizeLabel).filter { it.isNotBlank() }.joinToString(" "), 100)
}

fun searchAddress(words: String): String = "https://www.google.com/search?tbm=isch&q=" + URLEncoder.encode(words, "UTF-8")

fun isSecure(address: String?) = address != null && address.startsWith("https://", ignoreCase = true)

/**
 * The biggest finished picture showing in the window, or an empty text. The page behind an opened picture is still
 * there, so a picture with something solid over its middle does not count. An opened picture is often two on top of
 * each other, the small one first and the sharp one over it, so of two about as big on screen the sharper wins.
 */
internal val BIGGEST_PICTURE = """
(function () {
  function covered(i, x, y) {
    var over = document.elementsFromPoint(x, y);
    for (var k = 0; k < over.length; k++) {
      var e = over[k];
      if (e === i || e.contains(i)) return false;
      if (e.tagName === 'IMG' || /^rgb\(/.test(getComputedStyle(e).backgroundColor)) return true;
    }
    return false;
  }
  var best = null, area = 0, dots = 0;
  for (var k = 0; k < document.images.length; k++) {
    var i = document.images[k], n = i.naturalWidth * i.naturalHeight;
    if (!i.complete || i.naturalWidth < 60 || i.naturalHeight < 60 || getComputedStyle(i).visibility !== 'visible') continue;
    var r = i.getBoundingClientRect();
    var x = Math.max(r.left, 0), y = Math.max(r.top, 0), w = Math.min(r.right, innerWidth) - x, h = Math.min(r.bottom, innerHeight) - y;
    if (w <= 0 || h <= 0 || covered(i, x + w / 2, y + h / 2)) continue;
    if (w * h > area * 1.1 || (w * h >= area * 0.9 && n > dots)) { best = i; area = w * h; dots = n; }
  }
  var from = best ? (best.currentSrc || best.src || '') : '';
  return from.length > 12000000 ? '' : from;
})()
"""

/** The picture a page says it shows. Nothing from a page is trusted, so everything else is refused. */
sealed interface Picked {
    data class Link(val address: String) : Picked
    class Inside(val bytes: ByteArray) : Picked
}

/** [answer] is what evaluateJavascript gives back: one JSON value. */
fun readPicked(answer: String?): Picked? {
    if (answer.isNullOrEmpty() || answer.length > MOST_BYTES / 3 * 4 + MOST_ADDRESS) return null
    val text = try { JSONTokener(answer).nextValue() as? String } catch (_: JSONException) { null } ?: return null
    if (text.startsWith("data:image/")) {
        val comma = text.indexOf(',')
        if (comma < 0 || !text.substring(0, comma).endsWith(";base64")) return null
        val bytes = try { Base64.getDecoder().decode(text.substring(comma + 1)) } catch (_: IllegalArgumentException) { return null }
        return if (bytes.isEmpty() || bytes.size > MOST_BYTES) null else Picked.Inside(bytes)
    }
    if (!isSecure(text) || text.length > MOST_ADDRESS) return null
    val url = try { URL(text) } catch (_: MalformedURLException) { return null }
    return if (url.host.isNullOrEmpty() || url.userInfo != null) null else Picked.Link(text)
}

/** False when there is more than [most], or it takes too long. */
fun copyAtMost(from: InputStream, to: OutputStream, most: Int): Boolean {
    val end = System.nanoTime() + LONGEST_WAIT
    val part = ByteArray(16_384)
    var total = 0
    while (true) {
        val n = from.read(part)
        if (n < 0) return true
        total += n
        if (total > most || System.nanoTime() > end) return false
        to.write(part, 0, n)
    }
}

/** Puts the one picture the owner chose into [file]. [agent] is the browser's own name: many sites refuse a request without one. */
suspend fun loadPicture(picked: Picked, agent: String, file: File): Boolean = withContext(Dispatchers.IO) {
    try {
        when (picked) {
            is Picked.Inside -> { file.writeBytes(picked.bytes); true }
            is Picked.Link -> {
                // Android's own client never follows a redirect from https to http.
                val link = URL(picked.address).openConnection() as HttpURLConnection
                try {
                    link.connectTimeout = 10_000
                    link.readTimeout = 10_000
                    if (agent.isNotEmpty()) link.setRequestProperty("User-Agent", agent)
                    link.setRequestProperty("Accept", "image/webp,image/png,image/jpeg,image/*;q=0.8")
                    link.responseCode == 200 && link.contentLengthLong <= MOST_BYTES && link.inputStream.use { i -> file.outputStream().use { o -> copyAtMost(i, o, MOST_BYTES) } }
                } finally { link.disconnect() }
            }
        }
    } catch (_: IOException) { false }
}

/** [got] is the picture to say yes or no to, already small and on white. [problem] is a message to show. */
data class FindUi(val busy: Boolean = false, val got: String? = null, val problem: Int? = null)

class FindModel(
    private val context: Context, private val saved: SavedStateHandle,
    private val load: suspend (Picked, String, File) -> Boolean = ::loadPicture,
) : ViewModel() {
    private val _ui = MutableStateFlow(FindUi(got = saved.get<String>("got")?.takeIf { File(it).exists() }))
    val ui: StateFlow<FindUi> = _ui
    private var job: Job? = null

    /** One press, one picture. */
    fun take(answer: String?, agent: String) {
        if (_ui.value.busy) return
        val picked = readPicked(answer) ?: return _ui.update { FindUi(problem = R.string.edit_find_none) }
        _ui.value = FindUi(busy = true)
        job = viewModelScope.launch {
            val file = withContext(Dispatchers.IO) { File.createTempFile("found", null, context.cacheDir) }
            val path = if (load(picked, agent, file)) keepPhoto(context, file, fit = true) else { file.delete(); null }
            saved["got"] = path
            _ui.value = if (path == null) FindUi(problem = R.string.edit_find_failed) else FindUi(got = path)
        }
    }

    /** Hands over the picture. From here on it belongs to the item. */
    fun accept(): String? = _ui.value.got.also { forget() }

    fun again() { _ui.value.got?.let { File(it).delete() }; forget() }

    private fun forget() { job?.cancel(); saved["got"] = null; _ui.value = FindUi() }

    override fun onCleared() { _ui.value.got?.let { File(it).delete() } }
}
