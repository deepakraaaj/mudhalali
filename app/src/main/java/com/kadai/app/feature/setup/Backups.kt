package com.kadai.app.feature.setup

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteException
import androidx.core.content.edit
import androidx.room.RoomDatabase
import androidx.room.withTransaction
import com.kadai.app.Prefs
import com.kadai.app.data.AppDb
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant
import java.time.ZoneId
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private const val LAST_BACKUP = "lastBackupAt"
const val BACKUP_REMIND_DAYS = 7L

/** When the owner last sent or saved a backup. Null means never. */
fun lastBackupAt(prefs: Prefs): Long? = prefs.store.getLong(LAST_BACKUP, 0).takeIf { it > 0 }

fun markBackedUp(prefs: Prefs, at: Long) = prefs.store.edit { putLong(LAST_BACKUP, at) }

fun daysSince(at: Long, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    fun day(millis: Long) = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate().toEpochDay()
    return (day(now) - day(at)).coerceAtLeast(0)
}

enum class BadBackup { NOT_OURS, DAMAGED, TOO_NEW, NO_SPACE }

class BadBackupException(val reason: BadBackup, cause: Throwable? = null) : Exception(reason.name, cause)

/** A backup that passed every check and waits, unpacked, for the owner to say yes. */
class CheckedBackup(val stage: File, val photoFolder: File, val counts: ShopCounts, val shopName: String, val madeAt: Long)

/**
 * One zip holds the whole shop: `manifest.json` first, then `kadai.db`, then `photos/<number>.<type>`.
 * Inside the zipped database photo paths are those short names, so the file does not depend on the phone
 * that made it.
 */
class Backups(private val context: Context, private val db: AppDb, private val prefs: Prefs) {
    private val live: File = context.getDatabasePath(AppDb.FILE)

    // ---- Making ----

    /** Leaves one zip in the cache's "shared" folder, ready to send, and removes older ones. */
    suspend fun make(now: Long): File = withContext(Dispatchers.IO) {
        val work = File(context.cacheDir, "backup").fresh()
        try {
            val copy = File(work, AppDb.FILE)
            copyLive(copy)
            val photos = LinkedHashMap<String, File>()
            openPlain(copy).use { raw -> raw.renamePhotos { old -> old.ownPhoto()?.let { f -> photoName(photos.size, f).also { photos[it] = f } } } }
            val manifest = JSONObject().put("app", "kadai").put("format", 1).put("madeAt", now)
                .put("shopName", prefs.shopName).put("photos", photos.size)

            val zipped = File(work, "backup.zip")
            ZipOutputStream(zipped.outputStream().buffered()).use { zip ->
                zip.add(MANIFEST) { it.write(manifest.toString().toByteArray()) }
                zip.add(AppDb.FILE) { out -> copy.inputStream().use { it.copyTo(out) } }
                for ((name, file) in photos) zip.add(name) { out -> file.inputStream().use { it.copyTo(out) } }
            }
            val shared = File(context.cacheDir, "shared").apply { mkdirs() }
            shared.listFiles { f -> f.name.startsWith("kadai-backup-") }?.forEach { it.delete() }
            val date = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate()
            File(shared, "kadai-backup-$date.zip").also { Files.move(zipped.toPath(), it.toPath(), StandardCopyOption.REPLACE_EXISTING) }
        } finally {
            work.deleteRecursively()
        }
    }

    /**
     * Copies the live database while holding its write lock. The checkpoint empties the write-ahead log
     * first; if a reader kept that from finishing, the log is copied too, so nothing is ever left out.
     */
    private suspend fun copyLive(copy: File) {
        db.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(TRUNCATE)").use { it.moveToFirst() }
        db.withTransaction {
            live.copyTo(copy)
            live.beside("-wal").takeIf { it.length() > 0 }?.copyTo(copy.beside("-wal"))
        }
    }

    /** The photo, only when it is a real file inside this app's own folder. */
    private fun String.ownPhoto(): File? = File(this).canonicalFile
        .takeIf { it.startsWith(context.filesDir.canonicalFile) && it.isFile && it.length() <= MAX_PHOTO }

    private fun photoName(n: Int, file: File): String {
        val type = file.extension.lowercase().takeIf { it.matches(Regex("[a-z0-9]{1,5}")) } ?: "jpg"
        return "photos/$n.$type"
    }

    // ---- Checking ----

    /** Unpacks into a waiting folder and checks everything. The shop's own data is not touched. */
    suspend fun check(input: InputStream): CheckedBackup = withContext(Dispatchers.IO) {
        val stage = File(context.noBackupFilesDir, "restore").fresh()
        try {
            val manifest = unpack(input, stage)
            // A new folder each time, so restored photos never land on top of the current ones.
            val photoFolder = File(context.filesDir, "restored-${System.currentTimeMillis()}")
            val counts = checkDatabase(File(stage, AppDb.FILE), stage, photoFolder)
            CheckedBackup(stage, photoFolder, counts, manifest.optString("shopName").take(80), manifest.getLong("madeAt"))
        } catch (e: Exception) {
            stage.deleteRecursively()
            throw when (e) {
                is BadBackupException -> e
                is IOException, is SQLiteException, is JSONException, is IllegalArgumentException -> BadBackupException(BadBackup.DAMAGED, e)
                else -> e
            }
        }
    }

    private fun unpack(input: InputStream, stage: File): JSONObject {
        var room = stage.usableSpace - SPARE_SPACE
        var manifest: JSONObject? = null
        val seen = HashSet<String>()
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                val name = (zip.nextEntry ?: break).name
                // Only names this app writes are accepted, so no path can lead out of the folder.
                if (manifest == null && name != MANIFEST) bad(BadBackup.NOT_OURS)
                if (!seen.add(name)) bad(BadBackup.DAMAGED)
                when {
                    name == MANIFEST -> {
                        val bytes = ByteArrayOutputStream().also { zip.copyAtMost(it, MAX_MANIFEST) }
                        manifest = readManifest(bytes.toString("UTF-8"))
                    }
                    name == AppDb.FILE || PHOTO.matches(name) -> {
                        val limit = if (name == AppDb.FILE) MAX_DB else MAX_PHOTO
                        val file = File(stage, name).apply { parentFile!!.mkdirs() }
                        if (room <= 0) bad(BadBackup.NO_SPACE)
                        FileOutputStream(file).use { out ->
                            room -= zip.copyAtMost(out, minOf(limit, room), if (room < limit) BadBackup.NO_SPACE else BadBackup.DAMAGED)
                            out.fd.sync()
                        }
                    }
                    else -> bad(BadBackup.NOT_OURS)
                }
            }
        }
        val found = manifest ?: bad(BadBackup.NOT_OURS)
        if (AppDb.FILE !in seen || found.getInt("photos") != seen.size - 2) bad(BadBackup.DAMAGED)
        return found
    }

    private fun readManifest(text: String): JSONObject {
        val json = try { JSONObject(text) } catch (e: JSONException) { throw BadBackupException(BadBackup.NOT_OURS, e) }
        if (json.optString("app") != "kadai") bad(BadBackup.NOT_OURS)
        if (json.getInt("format") > 1) bad(BadBackup.TOO_NEW)
        return json
    }

    private suspend fun checkDatabase(file: File, stage: File, photoFolder: File): ShopCounts {
        val magic = ByteArray(16).also { b -> file.inputStream().use { it.read(b) } }
        if (!magic.contentEquals("SQLite format 3\u0000".toByteArray())) bad(BadBackup.DAMAGED)
        openPlain(file).use { raw ->
            if (raw.text("PRAGMA quick_check(1)") != "ok") bad(BadBackup.DAMAGED)
            if (raw.version > db.openHelper.readableDatabase.version) bad(BadBackup.TOO_NEW)
            // The app has no triggers or views of its own, so any in the file were planted.
            val planted = raw.text("SELECT COUNT(*) FROM sqlite_master WHERE type IN ('trigger', 'view')") != "0"
            val ours = raw.text("SELECT COUNT(*) FROM sqlite_master WHERE type = 'table' AND name IN ('room_master_table', 'product', 'party_entry')") == "3"
            if (raw.version < 1 || planted || !ours) bad(BadBackup.NOT_OURS)
            raw.renamePhotos { name -> name.takeIf { PHOTO.matches(it) && File(stage, it).isFile }?.let { File(photoFolder, it.substringAfter('/')).path } }
        }
        // Opening it the way the app will proves the app can start with it.
        val copy = AppDb.open(context, file.path).setJournalMode(RoomDatabase.JournalMode.TRUNCATE).build()
        try {
            if (copy.shape() != db.shape()) bad(BadBackup.DAMAGED)
            return copy.setup().counts()
        } catch (e: IllegalStateException) {
            throw BadBackupException(BadBackup.NOT_OURS, e)
        } finally {
            copy.close()
        }
    }

    // ---- Swapping ----

    /**
     * Makes the checked backup the shop's data. The database is closed for good, so whatever the result the
     * app must restart. On failure the old data is in place and the error is thrown.
     */
    suspend fun swapIn(backup: CheckedBackup) = withContext(Dispatchers.IO) {
        val oldPhotos = currentPhotos()
        val before = File(context.noBackupFilesDir, "before-restore").fresh()
        db.close()
        var swapped = false
        try {
            check(live.beside("-wal").length() == 0L && live.beside("-journal").length() == 0L) { "The old data is still in use" }
            live.copyTo(File(before, AppDb.FILE))
            val unpacked = File(backup.stage, "photos")
            if (unpacked.isDirectory) Files.move(unpacked.toPath(), backup.photoFolder.toPath())
            for (ending in listOf("-wal", "-shm", "-journal")) live.beside(ending).delete()
            // One atomic step: a phone that dies here starts with either the old shop or the new one.
            Files.move(File(backup.stage, AppDb.FILE).toPath(), live.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            swapped = true
            openPlain(live).use { check(it.text("SELECT COUNT(*) FROM product") != null) }
            prefs.store.edit(commit = true) {
                putString("shopName", backup.shopName)
                putBoolean("setupDone", true)
                putLong(LAST_BACKUP, backup.madeAt)
            }
        } catch (e: Exception) {
            if (swapped) File(before, AppDb.FILE).copyTo(live, overwrite = true)
            backup.photoFolder.deleteRecursively()
            throw e
        } finally {
            backup.stage.deleteRecursively()
        }
        before.deleteRecursively()
        oldPhotos.forEach { it.delete() }
    }

    private fun currentPhotos(): List<File> = PHOTO_TABLES.flatMap { table ->
        db.openHelper.readableDatabase.query("SELECT photoPath FROM $table WHERE photoPath IS NOT NULL").use { c ->
            buildList { while (c.moveToNext()) c.getString(0).ownPhoto()?.let { add(it) } }
        }
    }
}

private const val MANIFEST = "manifest.json"
private val PHOTO = Regex("""photos/\d{1,7}\.[a-z0-9]{1,5}""")
private val PHOTO_TABLES = listOf("product", "bill")
private const val MAX_MANIFEST = 64L * 1024
private const val MAX_PHOTO = 30L * 1024 * 1024
private const val MAX_DB = 1024L * 1024 * 1024
private const val SPARE_SPACE = 50L * 1024 * 1024

private fun bad(reason: BadBackup): Nothing = throw BadBackupException(reason)

private fun File.fresh(): File = apply { deleteRecursively(); if (!mkdirs()) throw IOException("No folder $this") }
private fun File.beside(ending: String) = File(path + ending)

private fun ZipOutputStream.add(name: String, write: (OutputStream) -> Unit) { putNextEntry(ZipEntry(name)); write(this); closeEntry() }

/** Counts real bytes, because a zip can lie about its sizes. */
private fun InputStream.copyAtMost(out: OutputStream, limit: Long, tooBig: BadBackup = BadBackup.DAMAGED): Long {
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val n = read(buffer)
        if (n < 0) return total
        total += n
        if (total > limit) bad(tooBig)
        out.write(buffer, 0, n)
    }
}

/** Opens a copy outside Room as one plain file. A damaged file is reported, not deleted. */
private fun openPlain(file: File): SQLiteDatabase =
    SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE) { }.also { it.text("PRAGMA journal_mode = DELETE") }

private fun SQLiteDatabase.text(sql: String): String? = rawQuery(sql, null).use { if (it.moveToFirst()) it.getString(0) else null }

private fun SQLiteDatabase.renamePhotos(rename: (String) -> String?) {
    beginTransaction()
    try {
        for (table in PHOTO_TABLES) {
            val rows = rawQuery("SELECT id, photoPath FROM $table WHERE photoPath IS NOT NULL", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getLong(0) to c.getString(1)) }
            }
            for ((id, path) in rows) execSQL("UPDATE $table SET photoPath = ? WHERE id = ?", arrayOf(rename(path), id))
        }
        setTransactionSuccessful()
    } finally {
        endTransaction()
    }
}

/** Every table with its columns, to tell a true copy of this app's database from a look-alike. */
private fun AppDb.shape(): Map<String, Set<String>> {
    val open = openHelper.writableDatabase
    val tables = open.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name <> 'android_metadata'").use { c ->
        buildList { while (c.moveToNext()) add(c.getString(0)) }
    }
    return tables.associateWith { table ->
        open.query("SELECT name, type, \"notnull\", pk FROM pragma_table_info(?)", arrayOf(table)).use { c ->
            buildSet { while (c.moveToNext()) add("${c.getString(0)} ${c.getString(1)} ${c.getInt(2)} ${c.getInt(3)}") }
        }
    }
}

/** Starts the app again from nothing, so no screen holds on to the old data. */
fun Context.restartApp() {
    val main = packageManager.getLaunchIntentForPackage(packageName)!!.component
    startActivity(Intent.makeRestartActivityTask(main))
    Runtime.getRuntime().exit(0)
}
