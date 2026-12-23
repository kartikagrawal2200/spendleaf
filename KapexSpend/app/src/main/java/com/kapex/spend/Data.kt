package com.kapex.spend

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import java.util.Locale
import java.util.UUID

object Brand {
    const val APP = "SpendLeaf"
    const val COMPANY = "KApex"
    const val PARENT = "KApex Tech"
    const val FOUNDER = "Kartik Agrawal"
    const val EMAIL = "kapex.support@gmail.com"
    const val LINKEDIN_URL = "https://www.linkedin.com/in/kartikagrawal2200/"
    const val INSTAGRAM_URL = "https://www.instagram.com/kapex_tech/"
    const val VERSION = "2.2.1"
}

data class Expense(
    val id: Long,
    val epochDay: Long,
    val amount: Double,
    val category: String,
    val note: String,
    val photoPath: String? = null
)

val CATEGORIES = listOf("Food", "Travel", "Shopping", "Bills", "Health", "Fun", "Other")
val CURRENCIES = listOf("₹", "$", "€", "£")

fun money(symbol: String, v: Double): String =
    symbol + String.format(Locale.getDefault(), "%,.2f", v)

fun compactMoney(symbol: String, v: Double): String = when {
    v >= 1_000_000 -> symbol + String.format(Locale.US, "%.1fM", v / 1_000_000)
    v >= 10_000 -> symbol + String.format(Locale.US, "%.0fk", v / 1_000)
    v >= 1_000 -> symbol + String.format(Locale.US, "%.1fk", v / 1_000)
    v % 1.0 == 0.0 -> symbol + v.toLong().toString()
    else -> symbol + String.format(Locale.US, "%.0f", v)
}

/**
 * Holds all app data locally on the device.
 * Expenses are stored in a structured SQLite table (SpendLeafDatabase) and mirrored
 * to Documents/SpendLeaf/spendleaf_backup.json so data survives app updates and reinstalls.
 */
class AppState(context: Context) {
    private val appContext = context.applicationContext
    private val sp = appContext.getSharedPreferences("kapex_spend", Context.MODE_PRIVATE)
    private val db = SpendLeafDatabase(appContext)

    val expenses = mutableStateListOf<Expense>()

    /** 0 = system default, 1 = light green, 2 = dark, 3 = white (default) */
    var themeMode by mutableIntStateOf(sp.getInt("theme", THEME_WHITE))
        private set

    var currency by mutableStateOf(sp.getString("currency", "₹") ?: "₹")
        private set

    var restoredFromBackupOnLaunch by mutableStateOf(false)
        private set

    /** Monthly spending limit in the chosen currency. 0.0 means "no limit set". Stored on the device only. */
    var monthlyBudget by mutableDoubleStateOf(loadMonthlyBudget())
        private set

    /** True once the user has tapped "Allow AI advice". Nothing is sent to the internet before that. */
    var aiConsent by mutableStateOf(sp.getBoolean(KEY_AI_CONSENT, false))
        private set

    /** True once the user has turned on the optional bill photo camera switch in Settings. */
    var billCameraEnabled by mutableStateOf(sp.getBoolean(KEY_BILL_CAMERA_ENABLED, false))
        private set

    /**
     * Random anonymous ID created on first use. It is sent with AI requests only so the server can
     * limit how many questions one install can ask per day. It is not linked to a name or account.
     */
    val installId: String
        get() = sp.getString(KEY_INSTALL_ID, null) ?: UUID.randomUUID().toString().also {
            sp.edit().putString(KEY_INSTALL_ID, it).apply()
        }

    init {
        migrateLegacyJsonIfNeeded()
        migrateWhiteThemeDefaultOnce()
        reloadFromDatabase()
        autoRestoreIfEmpty()
    }

    /**
     * Switches existing users to the new White theme once on update to 2.2.0.
     * After that, any theme the user picks in Settings is always kept.
     */
    private fun migrateWhiteThemeDefaultOnce() {
        if (!sp.getBoolean(KEY_MIGRATED_WHITE_V220, false)) {
            themeMode = THEME_WHITE
            sp.edit()
                .putInt("theme", THEME_WHITE)
                .putBoolean(KEY_MIGRATED_WHITE_V220, true)
                .apply()
        }
    }

    fun setTheme(mode: Int) {
        themeMode = mode
        sp.edit().putInt("theme", mode).apply()
        syncBackup()
    }

    fun changeCurrency(symbol: String) {
        currency = symbol
        sp.edit().putString("currency", symbol).apply()
        syncBackup()
    }

    /** Saves the monthly limit. Anything that is not a sane positive amount clears the limit. */
    fun updateMonthlyBudget(value: Double) {
        monthlyBudget = if (value > 0.0 && value <= MAX_BUDGET) value else 0.0
        sp.edit().putString(KEY_MONTHLY_BUDGET, monthlyBudget.toString()).apply()
    }

    fun updateAiConsent(allowed: Boolean) {
        aiConsent = allowed
        sp.edit().putBoolean(KEY_AI_CONSENT, allowed).apply()
    }

    fun updateBillCameraEnabled(enabled: Boolean) {
        billCameraEnabled = enabled
        sp.edit().putBoolean(KEY_BILL_CAMERA_ENABLED, enabled).apply()
    }

    private fun loadMonthlyBudget(): Double =
        sp.getString(KEY_MONTHLY_BUDGET, null)?.toDoubleOrNull()
            ?.takeIf { it > 0.0 && it <= MAX_BUDGET } ?: 0.0

    fun add(epochDay: Long, amount: Double, category: String, note: String, photoPath: String? = null) {
        val cleanNote = note.trim()
        val maxExistingId = expenses.maxOfOrNull { it.id } ?: 0L
        val nextId = maxOf(System.currentTimeMillis(), maxExistingId + 1L)
        val newExpense = Expense(nextId, epochDay, amount, category, cleanNote, photoPath)
        db.insertExpense(newExpense)
        expenses.add(0, newExpense)
        sp.edit().putBoolean(KEY_USER_CLEARED_ALL, false).apply()
        syncBackup()
    }

    fun update(id: Long, epochDay: Long, amount: Double, category: String, note: String, photoPath: String? = null) {
        val existingPhoto = expenses.firstOrNull { it.id == id }?.photoPath
        val resolvedPhoto = photoPath ?: existingPhoto
        val updated = Expense(id, epochDay, amount, category, note.trim(), resolvedPhoto)
        db.updateExpense(updated)
        val idx = expenses.indexOfFirst { it.id == id }
        if (idx >= 0) {
            expenses[idx] = updated
        } else {
            reloadFromDatabase()
        }
        syncBackup()
    }

    fun delete(id: Long) {
        val target = expenses.firstOrNull { it.id == id }
        BillPhotoHelper.deletePhoto(appContext, target?.photoPath)
        db.deleteExpense(id)
        expenses.removeAll { it.id == id }
        syncBackup()
    }

    fun clearAll() {
        BillPhotoHelper.deleteAllPhotos(appContext)
        db.clearExpenses()
        expenses.clear()
        sp.edit()
            .remove("expenses")
            .putBoolean(KEY_MIGRATED_SQLITE, true)
            .putBoolean(KEY_USER_CLEARED_ALL, true)
            .apply()
        syncBackup()
    }

    /**
     * Attempts automatic recovery from Documents/SpendLeaf/spendleaf_backup.json on reinstall
     * (useful on Android 8/9 when storage permission is granted, or Android 10+ when accessible).
     */
    fun tryAutoRestoreNow(): Boolean {
        if (expenses.isNotEmpty() || sp.getBoolean(KEY_USER_CLEARED_ALL, false)) return false
        val backup = LocalBackupManager.tryAutoRestore(appContext) ?: return false
        if (backup.expenses.isEmpty() && backup.currency == null && backup.themeMode == null) return false
        applyRestoredBackup(backup, mergeWithExisting = false)
        restoredFromBackupOnLaunch = true
        return true
    }

    /**
     * Restores expenses and preferences from a user-selected backup file without losing existing rows.
     */
    fun restoreBackupData(backup: LocalBackupData): Int {
        val addedCount = applyRestoredBackup(backup, mergeWithExisting = true)
        sp.edit().putBoolean(KEY_USER_CLEARED_ALL, false).apply()
        syncBackup()
        return addedCount
    }

    fun saveBackupNow(): Boolean =
        LocalBackupManager.saveBackupBlocking(appContext, expenses.toList(), currency, themeMode)

    private fun applyRestoredBackup(backup: LocalBackupData, mergeWithExisting: Boolean): Int {
        val existingIds = expenses.map { it.id }.toHashSet()
        val toInsert = if (mergeWithExisting) {
            backup.expenses.filter { it.id !in existingIds }
        } else {
            backup.expenses
        }
        if (toInsert.isNotEmpty()) {
            db.insertAllInTransaction(toInsert)
        }
        backup.currency?.let {
            currency = it
            sp.edit().putString("currency", it).apply()
        }
        backup.themeMode?.let {
            themeMode = it
            sp.edit().putInt("theme", it).apply()
        }
        reloadFromDatabase()
        return toInsert.size
    }

    private fun syncBackup() {
        LocalBackupManager.saveBackupAsync(appContext, expenses.toList(), currency, themeMode)
    }

    private fun autoRestoreIfEmpty() {
        if (expenses.isEmpty() && !sp.getBoolean(KEY_USER_CLEARED_ALL, false)) {
            tryAutoRestoreNow()
        }
    }

    private fun reloadFromDatabase() {
        expenses.clear()
        expenses.addAll(db.getAllExpenses())
    }

    /**
     * Migrates legacy SharedPreferences JSON expenses into SQLite once so updates preserve all user data.
     */
    private fun migrateLegacyJsonIfNeeded() {
        if (sp.getBoolean(KEY_MIGRATED_SQLITE, false)) return
        val rawJson = sp.getString("expenses", null)
        if (!rawJson.isNullOrBlank()) {
            val legacy = parseLegacyExpenses(rawJson)
            if (legacy.isNotEmpty()) {
                db.insertAllInTransaction(legacy)
                // Immediately mirror migrated records to local backup file.
                LocalBackupManager.saveBackupAsync(appContext, legacy, currency, themeMode)
            }
        }
        sp.edit()
            .putBoolean(KEY_MIGRATED_SQLITE, true)
            .remove("expenses")
            .apply()
    }

    private fun parseLegacyExpenses(rawJson: String): List<Expense> = try {
        val arr = JSONArray(rawJson)
        val seenIds = HashSet<Long>()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val epochDay = o.optLong("d", Long.MIN_VALUE)
                val amount = o.optDouble("a", Double.NaN)
                if (epochDay == Long.MIN_VALUE || amount.isNaN()) continue
                var id = o.optLong("id", System.currentTimeMillis() + i)
                while (!seenIds.add(id)) {
                    id++
                }
                add(
                    Expense(
                        id = id,
                        epochDay = epochDay,
                        amount = amount,
                        category = o.optString("c", CATEGORIES.last()).ifBlank { CATEGORIES.last() },
                        note = o.optString("n", "")
                    )
                )
            }
        }
    } catch (_: Exception) {
        emptyList()
    }

    companion object {
        private const val KEY_MIGRATED_SQLITE = "migrated_to_sqlite_v1"
        private const val KEY_USER_CLEARED_ALL = "user_cleared_all"
        private const val KEY_MONTHLY_BUDGET = "monthly_budget"
        private const val KEY_AI_CONSENT = "ai_consent"
        private const val KEY_INSTALL_ID = "install_id"
        private const val KEY_BILL_CAMERA_ENABLED = "bill_camera_enabled"
        private const val KEY_MIGRATED_WHITE_V220 = "migrated_white_theme_v220"
    }
}
