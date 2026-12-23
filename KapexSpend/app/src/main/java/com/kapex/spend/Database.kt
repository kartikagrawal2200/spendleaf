package com.kapex.spend

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/**
 * Local SQLite database storing all SpendLeaf expenses in a structured table.
 * Replaces raw JSON SharedPreferences storage while preserving offline-only privacy.
 */
class SpendLeafDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    DB_NAME,
    null,
    DB_VERSION
) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE $TABLE_EXPENSES (
                $COL_ID INTEGER PRIMARY KEY,
                $COL_EPOCH_DAY INTEGER NOT NULL,
                $COL_AMOUNT REAL NOT NULL,
                $COL_CATEGORY TEXT NOT NULL,
                $COL_NOTE TEXT NOT NULL,
                $COL_PHOTO_PATH TEXT
            )
            """.trimIndent()
        )
        // Index on epoch_day speeds up calendar month queries and dashboard range filters.
        db.execSQL("CREATE INDEX idx_expenses_epoch_day ON $TABLE_EXPENSES($COL_EPOCH_DAY)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            db.execSQL("ALTER TABLE $TABLE_EXPENSES ADD COLUMN $COL_PHOTO_PATH TEXT")
        }
    }

    fun getAllExpenses(): List<Expense> = try {
        val list = mutableListOf<Expense>()
        readableDatabase.query(
            TABLE_EXPENSES,
            arrayOf(COL_ID, COL_EPOCH_DAY, COL_AMOUNT, COL_CATEGORY, COL_NOTE, COL_PHOTO_PATH),
            null,
            null,
            null,
            null,
            "$COL_EPOCH_DAY DESC, $COL_ID DESC"
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(COL_ID)
            val dayIdx = cursor.getColumnIndexOrThrow(COL_EPOCH_DAY)
            val amtIdx = cursor.getColumnIndexOrThrow(COL_AMOUNT)
            val catIdx = cursor.getColumnIndexOrThrow(COL_CATEGORY)
            val noteIdx = cursor.getColumnIndexOrThrow(COL_NOTE)
            val photoIdx = cursor.getColumnIndex(COL_PHOTO_PATH)
            while (cursor.moveToNext()) {
                val photo = if (photoIdx >= 0 && !cursor.isNull(photoIdx)) {
                    cursor.getString(photoIdx).takeIf { it.isNotBlank() }
                } else null
                list.add(
                    Expense(
                        id = cursor.getLong(idIdx),
                        epochDay = cursor.getLong(dayIdx),
                        amount = cursor.getDouble(amtIdx),
                        category = cursor.getString(catIdx),
                        note = cursor.getString(noteIdx),
                        photoPath = photo
                    )
                )
            }
        }
        list
    } catch (_: Exception) {
        emptyList()
    }

    fun insertExpense(expense: Expense): Long = try {
        val values = ContentValues().apply {
            if (expense.id > 0L) put(COL_ID, expense.id)
            put(COL_EPOCH_DAY, expense.epochDay)
            put(COL_AMOUNT, expense.amount)
            put(COL_CATEGORY, expense.category)
            put(COL_NOTE, expense.note)
            if (expense.photoPath != null) put(COL_PHOTO_PATH, expense.photoPath) else putNull(COL_PHOTO_PATH)
        }
        writableDatabase.insertWithOnConflict(
            TABLE_EXPENSES,
            null,
            values,
            SQLiteDatabase.CONFLICT_REPLACE
        )
    } catch (_: Exception) {
        -1L
    }

    fun insertAllInTransaction(items: List<Expense>) {
        if (items.isEmpty()) return
        try {
            val db = writableDatabase
            db.beginTransaction()
            try {
                items.forEach { expense ->
                    val values = ContentValues().apply {
                        if (expense.id > 0L) put(COL_ID, expense.id)
                        put(COL_EPOCH_DAY, expense.epochDay)
                        put(COL_AMOUNT, expense.amount)
                        put(COL_CATEGORY, expense.category)
                        put(COL_NOTE, expense.note)
                        if (expense.photoPath != null) put(COL_PHOTO_PATH, expense.photoPath) else putNull(COL_PHOTO_PATH)
                    }
                    db.insertWithOnConflict(
                        TABLE_EXPENSES,
                        null,
                        values,
                        SQLiteDatabase.CONFLICT_REPLACE
                    )
                }
                db.setTransactionSuccessful()
            } finally {
                db.endTransaction()
            }
        } catch (_: Exception) {
        }
    }

    fun updateExpense(expense: Expense): Int = try {
        val values = ContentValues().apply {
            put(COL_EPOCH_DAY, expense.epochDay)
            put(COL_AMOUNT, expense.amount)
            put(COL_CATEGORY, expense.category)
            put(COL_NOTE, expense.note)
            if (expense.photoPath != null) put(COL_PHOTO_PATH, expense.photoPath) else putNull(COL_PHOTO_PATH)
        }
        writableDatabase.update(
            TABLE_EXPENSES,
            values,
            "$COL_ID = ?",
            arrayOf(expense.id.toString())
        )
    } catch (_: Exception) {
        0
    }

    fun deleteExpense(id: Long): Int = try {
        writableDatabase.delete(TABLE_EXPENSES, "$COL_ID = ?", arrayOf(id.toString()))
    } catch (_: Exception) {
        0
    }

    fun clearExpenses() {
        try {
            writableDatabase.delete(TABLE_EXPENSES, null, null)
        } catch (_: Exception) {
        }
    }

    companion object {
        private const val DB_NAME = "spendleaf.db"
        private const val DB_VERSION = 2
        private const val TABLE_EXPENSES = "expenses"
        private const val COL_ID = "id"
        private const val COL_EPOCH_DAY = "epoch_day"
        private const val COL_AMOUNT = "amount"
        private const val COL_CATEGORY = "category"
        private const val COL_NOTE = "note"
        private const val COL_PHOTO_PATH = "photo_path"
    }
}
