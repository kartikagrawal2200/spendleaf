package com.kapex.spend

import android.Manifest
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

data class LocalBackupData(
    val expenses: List<Expense>,
    val currency: String?,
    val themeMode: Int?
)

/**
 * Mirrors SpendLeaf data into a local file in Documents/SpendLeaf/spendleaf_backup.json
 * so user expenses survive app updates, uninstalls, and reinstalls completely offline.
 */
object LocalBackupManager {
    const val BACKUP_FILE_NAME = "spendleaf_backup.json"
    private const val RELATIVE_DIR = "Documents/SpendLeaf"
    private val ioExecutor = Executors.newSingleThreadExecutor()

    fun hasLegacyStoragePermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) return true
        val readGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    fun serializeBackupJson(
        expenses: List<Expense>,
        currency: String,
        themeMode: Int
    ): String {
        val arr = JSONArray()
        expenses.forEach { e ->
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("d", e.epochDay)
                    .put("a", if (e.amount.isFinite()) e.amount else 0.0) // JSON cannot hold NaN/Infinity
                    .put("c", e.category)
                    .put("n", e.note)
            )
        }
        return JSONObject()
            .put("version", 1)
            .put("app", Brand.APP)
            .put("currency", currency)
            .put("theme", themeMode)
            .put("updatedAt", System.currentTimeMillis())
            .put("expenses", arr)
            .toString(2)
    }

    fun deserializeBackupJson(raw: String): LocalBackupData? {
        if (raw.isBlank()) return null
        return try {
            val root = JSONObject(raw)
            val arr = root.optJSONArray("expenses") ?: return null
            val seenIds = HashSet<Long>()
            val list = buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val epochDay = o.optLong("d", Long.MIN_VALUE)
                    val amount = o.optDouble("a", Double.NaN)
                    if (epochDay == Long.MIN_VALUE || amount.isNaN() || amount < 0.0) continue
                    var id = o.optLong("id", System.currentTimeMillis() + i)
                    while (!seenIds.add(id)) id++
                    add(
                        Expense(
                            id = id,
                            epochDay = epochDay,
                            amount = amount,
                            category = o.optString("c", CATEGORIES.last()).ifBlank { CATEGORIES.last() },
                            note = o.optString("n", ""),
                            photoPath = null // Photos are never copied into Documents/SpendLeaf backup.
                        )
                    )
                }
            }
            val cur = root.optString("currency", "").takeIf { it in CURRENCIES }
            val theme = if (root.has("theme")) root.optInt("theme", 0).coerceIn(0, 2) else null
            LocalBackupData(expenses = list, currency = cur, themeMode = theme)
        } catch (_: Exception) {
            null
        }
    }

    fun saveBackupAsync(
        context: Context,
        expenses: List<Expense>,
        currency: String,
        themeMode: Int
    ) {
        val snapshot = expenses.toList()
        val appCtx = context.applicationContext
        // The backup runs on a background thread. An uncaught error there would close the whole app,
        // and a failed backup must never stop a user from saving an expense, so swallow everything.
        try {
            ioExecutor.execute {
                try {
                    saveBackupBlocking(appCtx, snapshot, currency, themeMode)
                } catch (_: Throwable) {
                    // Backup is best-effort only.
                }
            }
        } catch (_: Exception) {
            // e.g. executor rejected the task; ignore.
        }
    }

    fun saveBackupBlocking(
        context: Context,
        expenses: List<Expense>,
        currency: String,
        themeMode: Int
    ): Boolean {
        return try {
            // Building the JSON is inside the try block too, so any problem here returns false instead of crashing.
            val payload = serializeBackupJson(expenses, currency, themeMode)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                writeViaMediaStore(context, payload)
            } else {
                writeLegacyFile(context, payload)
            }
        } catch (_: Exception) {
            false
        }
    }

    fun tryAutoRestore(context: Context): LocalBackupData? {
        return try {
            val raw = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                readViaMediaStore(context) ?: readLegacyFileIfReadable(context)
            } else {
                readLegacyFileIfReadable(context)
            }
            raw?.let { deserializeBackupJson(it) }
        } catch (_: Exception) {
            null
        }
    }

    fun saveBackupToUri(
        context: Context,
        uri: Uri,
        expenses: List<Expense>,
        currency: String,
        themeMode: Int
    ): Boolean {
        return try {
            val payload = serializeBackupJson(expenses, currency, themeMode)
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            } != null
        } catch (_: Exception) {
            false
        }
    }

    fun readBackupFromUri(context: Context, uri: Uri): LocalBackupData? {
        return try {
            val raw = context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            } ?: return null
            deserializeBackupJson(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun writeLegacyFile(context: Context, payload: String): Boolean {
        if (!hasLegacyStoragePermission(context)) return false
        @Suppress("DEPRECATION")
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val dir = File(docs, Brand.APP)
        if (!dir.exists() && !dir.mkdirs()) return false
        val target = File(dir, BACKUP_FILE_NAME)
        val tmp = File(dir, "$BACKUP_FILE_NAME.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (target.exists()) target.delete()
        return tmp.renameTo(target)
    }

    private fun readLegacyFileIfReadable(context: Context): String? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q && !hasLegacyStoragePermission(context)) {
            return null
        }
        @Suppress("DEPRECATION")
        val docs = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS)
        val file = File(File(docs, Brand.APP), BACKUP_FILE_NAME)
        if (!file.exists() || !file.canRead()) return null
        return file.readText(Charsets.UTF_8)
    }

    private fun writeViaMediaStore(context: Context, payload: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val resolver = context.contentResolver
        val collection = MediaStore.Files.getContentUri("external")

        // Try updating our existing backup file first so we don't accumulate duplicate files.
        val existingUri = findMediaStoreBackupUri(context)
        if (existingUri != null) {
            try {
                resolver.openOutputStream(existingUri, "wt")?.use { out ->
                    out.write(payload.toByteArray(Charsets.UTF_8))
                    out.flush()
                    return true
                }
            } catch (_: Exception) {
                // Fall through and insert a new owned entry if the previous install owned that URI.
            }
        }

        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, BACKUP_FILE_NAME)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "$RELATIVE_DIR/")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: return false
        return try {
            resolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(payload.toByteArray(Charsets.UTF_8))
                out.flush()
            }
            val done = ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            true
        } catch (_: Exception) {
            try {
                resolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
            false
        }
    }

    private fun readViaMediaStore(context: Context): String? {
        val uri = findMediaStoreBackupUri(context) ?: return null
        return try {
            context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use {
                it.readText()
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun findMediaStoreBackupUri(context: Context): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return null
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(MediaStore.MediaColumns._ID)
        val selection =
            "${MediaStore.MediaColumns.DISPLAY_NAME} LIKE ? AND ${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
        val selectionArgs = arrayOf("spendleaf_backup%", "$RELATIVE_DIR%")
        return try {
            context.contentResolver.query(
                collection,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.MediaColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val id = cursor.getLong(cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID))
                    ContentUris.withAppendedId(collection, id)
                } else {
                    null
                }
            }
        } catch (_: Exception) {
            null
        }
    }
}
