package com.kadai.app.feature.edit

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** A name and size found on Open Food Facts. Only a suggestion: the owner decides. */
data class Suggestion(val name: String, val size: String)

/** Sends the barcode and nothing else. Null when offline, slow, unknown or anything else goes wrong. */
suspend fun lookUp(barcode: String): Suggestion? = withContext(Dispatchers.IO) {
    if (!Regex("\\d{8,14}").matches(barcode)) return@withContext null
    try {
        val link = URL("https://world.openfoodfacts.org/api/v2/product/$barcode.json?fields=product_name,brands,quantity").openConnection() as HttpURLConnection
        try {
            link.connectTimeout = 5000
            link.readTimeout = 5000
            link.setRequestProperty("User-Agent", "Kadai-Android/1.0")
            if (link.responseCode != 200) return@withContext null
            val reply = CharArray(16_384)
            var length = 0
            link.inputStream.reader().use {
                while (length < reply.size) { val n = it.read(reply, length, reply.size - length); if (n < 0) break; length += n }
            }
            readSuggestion(String(reply, 0, length))
        } finally { link.disconnect() }
    } catch (_: IOException) { null }
}

fun readSuggestion(json: String): Suggestion? {
    val product = try { JSONObject(json).optJSONObject("product") } catch (_: JSONException) { null } ?: return null
    fun text(key: String, max: Int) = if (product.isNull(key)) "" else cleanText(product.optString(key), max)
    val name = text("product_name", 60).ifEmpty { return null }
    val brand = text("brands", 60).substringBefore(',').trim()
    return Suggestion(cleanText(if (name.contains(brand, ignoreCase = true)) name else "$brand $name", 60), text("quantity", 20))
}
