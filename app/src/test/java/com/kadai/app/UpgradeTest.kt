package com.kadai.app

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.AppDb
import com.kadai.app.data.Shop
import com.kadai.app.feature.setup.matchStarters
import com.kadai.app.feature.setup.readBrands
import com.kadai.app.feature.setup.readStarter
import com.kadai.app.feature.setup.withBrands
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** A shop made with the first version must open with nothing lost. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class)
class UpgradeTest {
    @Test fun `version 1 keeps its items and gets groups and photos`() = runTest {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val file = app.getDatabasePath("old.db").apply { parentFile!!.mkdirs(); delete() }
        val schema = JSONObject(File("schemas/com.kadai.app.data.AppDb/1.json").readText()).getJSONObject("database")
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            val tables = schema.getJSONArray("entities")
            for (i in 0 until tables.length()) tables.getJSONObject(i).let { t ->
                fun sql(o: JSONObject) = o.getString("createSql").replace("\${TABLE_NAME}", t.getString("tableName"))
                db.execSQL(sql(t))
                t.optJSONArray("indices")?.let { for (k in 0 until it.length()) db.execSQL(sql(it.getJSONObject(k))) }
            }
            schema.getJSONArray("setupQueries").let { for (i in 0 until it.length()) db.execSQL(it.getString(i)) }
            for ((id, name) in listOf(1 to "Toor dal", 2 to "My own thing")) db.execSQL(
                "INSERT INTO product(id, nameEn, nameTa, sizeLabel, unit, shape, color, pricePaise, trackExpiry, stockMilli, lowMilli, archived, createdAt, searchKey) VALUES($id, '$name', '', '', 'KG', 'SACK', 1, 16500, 1, 12500, 1000, 0, 0, '')",
            )
            db.version = 1
        }
        val db = AppDb.open(app, "old.db").allowMainThreadQueries().build()
        val shop = Shop(db)
        shop.matchStarters(withBrands(app.readStarter(), app.readBrands()).all)
        val dal = shop.product(1).first()!!
        assertEquals(listOf("DAL", 16_500L, 12_500L), listOf(dal.category, dal.pricePaise, dal.stockMilli))
        assertEquals("a photo", true, dal.picture.isNotEmpty())
        assertEquals(listOf("My own thing", ""), shop.product(2).first()!!.let { listOf(it.nameEn, it.category) })
        assertEquals(2, db.products().count().first())
        db.close()
    }
}
