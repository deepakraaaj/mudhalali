package com.kadai.app

import android.content.Context
import android.content.SharedPreferences
import android.os.SystemClock
import androidx.core.content.edit
import java.security.MessageDigest
import java.security.SecureRandom

/** Small settings. Read synchronously because the language is needed before the first frame. */
class Prefs(context: Context) {
    val store: SharedPreferences = context.getSharedPreferences("kadai", Context.MODE_PRIVATE)

    /** "ta" or "en". */
    var language: String
        get() = store.getString("language", "ta")!!
        set(v) = store.edit(commit = true) { putString("language", v) }

    var shopName: String
        get() = store.getString("shopName", "")!!
        set(v) = store.edit { putString("shopName", v.trim()) }

    var setupDone: Boolean
        get() = store.getBoolean("setupDone", false)
        set(v) = store.edit { putBoolean("setupDone", v) }

    /** The app version whose ready list was last matched to the shop. */
    var listSeen: Int
        get() = store.getInt("listSeen", 0)
        set(v) = store.edit { putInt("listSeen", v) }

    /** The version whose news the owner has seen. */
    var newsSeen: String
        get() = store.getString("newsSeen", "")!!
        set(v) = store.edit { putString("newsSeen", v) }

    /** The newer version a notification was already shown for. */
    var updateTold: String
        get() = store.getString("updateTold", "")!!
        set(v) = store.edit { putString("updateTold", v) }

    val hasPin: Boolean get() = store.contains("pin")

    fun setPin(pin: String?) = store.edit {
        remove("pinMisses"); remove("pinNextAt")
        if (pin == null) { remove("pin"); remove("salt") } else {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
            putString("salt", salt); putString("pin", hash(pin, salt))
        }
    }

    /**
     * How long until another PIN may be tried. Measured by the time since the phone was switched on, so changing
     * the date does not help. Switching the phone off and on starts the wait again.
     */
    fun pinWaitMs(now: Long = SystemClock.elapsedRealtime()): Long {
        val wait = waitAfter(store.getInt("pinMisses", 0))
        val left = store.getLong("pinNextAt", 0) - now
        if (left <= wait) return left.coerceAtLeast(0)
        store.edit { putLong("pinNextAt", now + wait) }
        return wait
    }

    /** False when the PIN is wrong, or when it is too soon to try again. */
    fun tryPin(pin: String, now: Long = SystemClock.elapsedRealtime()): Boolean {
        if (pinWaitMs(now) > 0) return false
        if (pinMatches(pin)) { store.edit { remove("pinMisses"); remove("pinNextAt") }; return true }
        val misses = store.getInt("pinMisses", 0) + 1
        store.edit(commit = true) { putInt("pinMisses", misses); putLong("pinNextAt", now + waitAfter(misses)) }
        return false
    }

    /** 30 seconds from the fifth miss, doubling with each one after it up to 15 minutes. */
    private fun waitAfter(misses: Int): Long = if (misses < 5) 0 else (30_000L shl (misses - 5).coerceAtMost(5)).coerceAtMost(900_000)

    private fun pinMatches(pin: String): Boolean = store.getString("pin", null) == hash(pin, store.getString("salt", "")!!)

    private fun hash(pin: String, salt: String): String =
        MessageDigest.getInstance("SHA-256").digest((salt + pin).toByteArray()).joinToString("") { "%02x".format(it) }
}
