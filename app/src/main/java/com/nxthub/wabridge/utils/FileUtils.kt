package com.nxthub.wabridge.utils

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.nxthub.wabridge.data.database.AppDatabase
import com.nxthub.wabridge.domain.model.AttachmentInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

object AttachmentStorage {
    const val MAX_BYTES = 100L * 1024 * 1024

    fun dir(context: Context): File = File(context.filesDir, "attachments").apply { mkdirs() }

    /** Copies a picked file into app-private storage so it stays available and can be shared via FileProvider. */
    suspend fun importFile(context: Context, uri: Uri): Result<AttachmentInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            var name = "file"
            var size = -1L
            resolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val ni = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (ni >= 0) c.getString(ni)?.let { name = it }
                    val si = c.getColumnIndex(OpenableColumns.SIZE)
                    if (si >= 0 && !c.isNull(si)) size = c.getLong(si)
                }
            }
            if (size > MAX_BYTES) error("\"$name\" is larger than 100 MB and cannot be shared reliably.")
            val safe = name.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(80)
            val dest = File(dir(context), "${UUID.randomUUID().toString().take(8)}_$safe")
            val input = resolver.openInputStream(uri) ?: error("Could not open \"$name\".")
            input.use { src -> dest.outputStream().use { out -> src.copyTo(out) } }
            if (dest.length() > MAX_BYTES) {
                dest.delete()
                error("\"$name\" is larger than 100 MB and cannot be shared reliably.")
            }
            val mime = resolver.getType(uri)?.takeIf { it != "application/octet-stream" } ?: guessMime(name)
            AttachmentInfo(dest.absolutePath, name, mime, dest.length())
        }
    }

    fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    /** Safe content:// URI for sharing. Never exposes file:// URIs. */
    fun uriFor(context: Context, path: String): Uri =
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", File(path))

    /** Deletes stored files that are no longer referenced by any campaign or template. */
    suspend fun cleanup(context: Context, keepPaths: Set<String>) = withContext(Dispatchers.IO) {
        dir(context).listFiles()?.forEach { f ->
            if (f.absolutePath !in keepPaths) f.delete()
        }
    }
}

object BackupUtils {
    private val SQLITE_MAGIC = "SQLite format 3\u0000".toByteArray(Charsets.ISO_8859_1)

    suspend fun export(context: Context, database: AppDatabase, dest: Uri): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                // Flush the write-ahead log so the main file holds all data.
                database.openHelper.writableDatabase.query("PRAGMA wal_checkpoint(FULL)").use { it.moveToFirst() }
                val file = context.getDatabasePath(AppDatabase.NAME)
                val out = context.contentResolver.openOutputStream(dest) ?: return@runCatching false
                out.use { o -> file.inputStream().use { it.copyTo(o) } }
                true
            }.getOrDefault(false)
        }

    /** Validates the file, then replaces the live database. The app must be restarted afterwards. */
    suspend fun restore(context: Context, source: Uri): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val temp = File(context.cacheDir, "restore.db")
            val input = context.contentResolver.openInputStream(source) ?: error("Could not open the backup file.")
            input.use { src -> temp.outputStream().use { src.copyTo(it) } }

            val header = ByteArray(SQLITE_MAGIC.size)
            temp.inputStream().use { it.read(header) }
            if (!header.contentEquals(SQLITE_MAGIC)) {
                temp.delete()
                error("This file is not a WABridge backup.")
            }
            val version = SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READONLY).use { it.version }
            if (version != AppDatabase.SCHEMA_VERSION) {
                temp.delete()
                error("This backup was made by an incompatible version of WABridge.")
            }

            AppDatabase.closeInstance()
            val target = context.getDatabasePath(AppDatabase.NAME)
            File(target.path + "-wal").delete()
            File(target.path + "-shm").delete()
            temp.copyTo(target, overwrite = true)
            temp.delete()
            Unit
        }
    }
}
