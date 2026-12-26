package com.kadai.app

import android.content.Context
import android.content.SharedPreferences
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.kadai.app.feature.update.UpdateJob
import com.kadai.app.ui.KadaiRoot
import com.kadai.app.ui.KadaiTheme
import com.kadai.app.ui.MoneyGate

class MainActivity : ComponentActivity() {
    // Held here because the settings keep only a weak link to it.
    private val settingsChanged = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> hideFromRecents() }

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.inLanguage(Prefs(base).language))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The shelf is always light, so the clock and battery stay dark even when the phone is in dark mode.
        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT).let { enableEdgeToEdge(it, it) }
        kadai.prefs.store.registerOnSharedPreferenceChangeListener(settingsChanged)
        hideFromRecents()
        UpdateJob.schedule(this)
        setContent { KadaiTheme { KadaiRoot() } }
    }

    override fun onStop() {
        super.onStop()
        MoneyGate.unlocked = false
    }

    override fun onDestroy() {
        kadai.prefs.store.unregisterOnSharedPreferenceChangeListener(settingsChanged)
        super.onDestroy()
    }

    /** With a PIN set, what it hides must not stay readable in the phone's list of recent apps. */
    private fun hideFromRecents() {
        val hide = kadai.prefs.hasPin
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(!hide)
        // Older phones have only this, which also blocks screenshots.
        else window.setFlags(if (hide) WindowManager.LayoutParams.FLAG_SECURE else 0, WindowManager.LayoutParams.FLAG_SECURE)
    }
}
