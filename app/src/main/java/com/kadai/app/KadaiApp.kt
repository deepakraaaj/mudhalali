package com.kadai.app

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.kadai.app.data.AppDb
import com.kadai.app.data.Shop
import com.kadai.app.feature.setup.matchStarters
import com.kadai.app.feature.setup.readBrands
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.setup.withBrands
import com.kadai.app.feature.update.Updates
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Locale

/** The few objects the whole app shares. */
class KadaiApp : Application() {
    val prefs by lazy { Prefs(this) }
    val db by lazy { AppDb.open(this, AppDb.FILE).build() }
    val shop by lazy { Shop(db) }
    val updates by lazy { Updates(this) }

    /** For writes that must finish even when the screen that started them is gone. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        // A newer app can know photos and groups the shop's items do not have yet.
        if (prefs.listSeen < BuildConfig.VERSION_CODE) scope.launch(Dispatchers.IO) {
            try { shop.matchStarters(withBrands(readStarter(), readBrands()).all); prefs.listSeen = BuildConfig.VERSION_CODE } catch (e: Exception) { Log.e("Kadai", "Photos not matched", e) }
        }
    }
}

val Context.kadai: KadaiApp get() = applicationContext as KadaiApp

@Composable
fun kadai(): KadaiApp = LocalContext.current.kadai

/** [this] context speaking the language chosen in the app, whatever the phone's language is. */
fun Context.inLanguage(language: String): Context {
    val locale = Locale.forLanguageTag(language)
    Locale.setDefault(locale)
    val config = Configuration(resources.configuration)
    config.setLocale(locale)
    return createConfigurationContext(config)
}
