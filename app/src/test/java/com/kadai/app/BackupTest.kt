package com.kadai.app

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.kadai.app.data.*
import com.kadai.app.domain.DayCount
import com.kadai.app.feature.setup.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
class BackupTest {
    private val app: KadaiApp = ApplicationProvider.getApplicationContext()
    private val backups by lazy { Backups(app, app.db, app.prefs) }
    private val madeAt = 1_766_600_000_000L

    private fun photo(name: String, bytes: ByteArray) = File(app.filesDir, name).apply { parentFile!!.mkdirs(); writeBytes(bytes) }

    @Before fun fill() = runBlocking {
        app.prefs.shopName = "முருகன் ஸ்டோர்"
        val soap = app.shop.saveProduct(Product(nameEn = "Soap", nameTa = "சோப்பு", pricePaise = 3000, photoPath = photo("photos/soap.jpg", byteArrayOf(1, 2, 3)).path))
        app.shop.saveProduct(Product(nameEn = "Lost photo", photoPath = File(app.filesDir, "photos/gone.jpg").path))
        app.shop.addStock(soap, 20_000, 2500, 21_000)
        val ravi = app.shop.saveParty(Party(kind = PartyKind.CUSTOMER, name = "Ravi"), 50_000)
        app.shop.sell(soap, 2_000, PayMode.CREDIT, ravi)
        val agency = app.shop.saveParty(Party(kind = PartyKind.SUPPLIER, name = "Agency"))
        app.shop.saveBill(agency, listOf(BillLine(soap, 5_000, 2500, null)), 12_500, "B1", photoPath = photo("bills/b1.png", byteArrayOf(9, 8)).path)
        app.shop.closeDay(app.shop.today(), DayCount(0, 100, 0))
    }

    private suspend fun AppDb.everything() = listOf(
        setup().names(), setup().counts(), products().batches(1), parties().entries(1), parties().entries(2), products().get(1)!!.copy(photoPath = null), extra().bill(1)!!.copy(photoPath = null),
    )

    private fun entries(zip: ByteArray) = ZipInputStream(zip.inputStream()).use { z -> generateSequence { z.nextEntry }.map { it.name to z.readBytes() }.toList() }
    private fun zipOf(entries: List<Pair<String, ByteArray>>) = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { z -> for ((name, bytes) in entries) { z.putNextEntry(ZipEntry(name)); z.write(bytes); z.closeEntry() } }
    }.toByteArray()

    /** The good backup with its database changed by [edit]. */
    private fun withDatabase(zip: ByteArray, edit: (SQLiteDatabase) -> Unit): ByteArray = zipOf(entries(zip).map { (name, bytes) ->
        if (name != "kadai.db") name to bytes else {
            val f = File(app.cacheDir, "edit.db").apply { writeBytes(bytes) }
            SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE).use(edit)
            name to f.readBytes()
        }
    })

    @Test fun `what is backed up comes back, photos and all`() = runBlocking {
        val before = app.db.everything()
        val file = backups.make(madeAt)
        assertEquals(listOf("manifest.json", "kadai.db", "photos/0.jpg", "photos/1.png"), entries(file.readBytes()).map { it.first })

        // Life goes on, then the owner brings the backup back.
        val later = photo("photos/later.jpg", byteArrayOf(7))
        app.shop.saveProduct(Product(nameEn = "Added later", photoPath = later.path))
        app.prefs.shopName = "Other"
        val checked = file.inputStream().use { backups.check(it) }
        assertEquals(before[1], checked.counts); assertEquals("முருகன் ஸ்டோர்", checked.shopName); assertEquals(madeAt, checked.madeAt)
        assertEquals("checking changes nothing", 3, app.db.setup().names().size)
        backups.swapIn(checked)

        val restored = Room.databaseBuilder(app, AppDb::class.java, AppDb.FILE).build()
        try {
            assertEquals(before, restored.everything())
            assertArrayEquals(byteArrayOf(1, 2, 3), File(restored.products().get(1)!!.photoPath!!).readBytes())
            assertTrue(File(restored.products().get(1)!!.photoPath!!).startsWith(app.filesDir))
            assertNull("a photo already missing stays missing", restored.products().get(2)!!.photoPath)
            assertArrayEquals(byteArrayOf(9, 8), File(restored.extra().bill(1)!!.photoPath!!).readBytes())
            Shop(restored).sell(1, 1_000)
        } finally { restored.close() }
        assertEquals("முருகன் ஸ்டோர்", app.prefs.shopName)
        assertTrue(app.prefs.setupDone)
        assertEquals(madeAt, lastBackupAt(app.prefs))
        assertFalse("replaced photos are cleared", later.exists())
        assertFalse(File(app.noBackupFilesDir, "restore").exists()); assertFalse(File(app.noBackupFilesDir, "before-restore").exists())
    }

    @Test fun `a list being read does not keep the latest entries out of the backup`() = runBlocking {
        app.db.openHelper.writableDatabase.query("SELECT * FROM product, party").use { reader ->
            reader.moveToFirst()
            app.shop.saveProduct(Product(nameEn = "Last minute"))
            val checked = backups.make(madeAt).inputStream().use { backups.check(it) }
            assertEquals(3, checked.counts.items)
        }
    }

    private suspend fun refuses(reason: BadBackup, bytes: ByteArray, what: String) {
        val before = app.db.everything()
        try { backups.check(bytes.inputStream()); fail("$what was accepted") } catch (e: BadBackupException) { assertEquals(what, reason, e.reason) }
        assertEquals(before, app.db.everything())
        assertFalse(what, File(app.noBackupFilesDir, "restore").exists())
    }

    @Test fun `damaged files are refused`() = runBlocking {
        val good = backups.make(madeAt).readBytes()
        val parts = entries(good)
        refuses(BadBackup.DAMAGED, good.copyOf(good.size / 2), "cut short")
        refuses(BadBackup.DAMAGED, zipOf(parts.dropLast(1)), "a photo missing")
        refuses(BadBackup.DAMAGED, zipOf(parts.filter { it.first != "kadai.db" }), "no database")
        refuses(BadBackup.DAMAGED, zipOf(parts.map { (n, b) -> n to if (n == "kadai.db") b.copyOf(b.size / 3) else b }), "database cut short")
        refuses(BadBackup.DAMAGED, zipOf(parts.map { (n, b) -> n to if (n == "kadai.db") "hello".toByteArray() else b }), "not a database")
        refuses(BadBackup.DAMAGED, withDatabase(good) { it.execSQL("ALTER TABLE party ADD COLUMN extra TEXT") }, "changed tables")
    }

    @Test fun `files from elsewhere are refused`() = runBlocking {
        val good = backups.make(madeAt).readBytes()
        refuses(BadBackup.NOT_OURS, ByteArray(5000) { it.toByte() }, "a photo")
        refuses(BadBackup.NOT_OURS, ByteArray(0), "empty")
        refuses(BadBackup.NOT_OURS, zipOf(listOf("word/document.xml" to "<x/>".toByteArray())), "a document")
        refuses(BadBackup.NOT_OURS, zipOf(listOf("manifest.json" to "{\"app\":\"other\"}".toByteArray())), "another app")
        refuses(BadBackup.NOT_OURS, withDatabase(good) { it.execSQL("DROP TABLE product") }, "another database")
        refuses(BadBackup.NOT_OURS, withDatabase(good) { it.execSQL("UPDATE room_master_table SET identity_hash = 'x'") }, "another build's database")
        refuses(BadBackup.TOO_NEW, withDatabase(good) { it.version = 99 }, "a newer app")
    }

    @Test fun `malicious files are refused and nothing lands outside`() = runBlocking {
        val good = backups.make(madeAt).readBytes()
        val parts = entries(good)
        val outside = listOf("../evil.txt", "photos/../../evil.txt", "/evil.txt", "photos/evil.txt/../1.jpg", "shared_prefs/kadai.xml")
        for (name in outside) {
            try { backups.check(zipOf(parts + (name to byteArrayOf(1))).inputStream()); fail(name) } catch (_: BadBackupException) { }
        }
        assertEquals(emptyList<File>(), app.dataDir.walk().filter { it.name.startsWith("evil") }.toList())
        refuses(BadBackup.NOT_OURS, withDatabase(good) { it.execSQL("CREATE TRIGGER t AFTER INSERT ON product BEGIN DELETE FROM party; END") }, "a trigger")
        refuses(BadBackup.DAMAGED, zipOf(listOf("manifest.json" to ByteArray(200_000) { ' '.code.toByte() })), "a huge manifest")
        // A path planted in the database must not reach other files on the phone.
        val planted = withDatabase(good) { it.execSQL("UPDATE product SET photoPath = '/data/data/com.kadai.app/shared_prefs/kadai.xml'") }
        backups.swapIn(backups.check(planted.inputStream()))
        val restored = Room.databaseBuilder(app, AppDb::class.java, AppDb.FILE).build()
        try { assertNull(restored.products().get(1)!!.photoPath) } finally { restored.close() }
    }

    @Test fun `days since a backup count calendar days`() {
        val india = ZoneId.of("Asia/Kolkata")
        val night = java.time.ZonedDateTime.of(2026, 12, 24, 23, 50, 0, 0, india).toInstant().toEpochMilli()
        assertEquals(0L, daysSince(night, night + 60_000, india))
        assertEquals(1L, daysSince(night, night + 20 * 60_000, india))
        assertTrue(SettingsState(daysSinceBackup = 8).backupIsOld)
        assertFalse(SettingsState(daysSinceBackup = 7).backupIsOld)
        assertTrue(SettingsState(daysSinceBackup = null).backupIsOld)
    }
}
