package com.kapex.spend

import java.time.LocalDate
import java.time.YearMonth
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

/*
 * Budget logic for SpendLeaf 2.0.
 *
 * Everything in this file is plain Kotlin (no Android, no Compose) so it is fast to unit test
 * and works fully OFFLINE. The online Gemini advisor (AiClient.kt) only adds friendlier wording
 * on top of the numbers calculated here; if the network is unavailable the app uses
 * offlineAdvice() below instead, so the user always gets an answer.
 */

/** Largest monthly limit we accept. Stops typos like 99999999999 from breaking the UI. */
const val MAX_BUDGET = 1_000_000_000.0

/** Longest question (characters) the user can send to the AI advisor. */
const val MAX_QUESTION_CHARS = 300

enum class BudgetLevel {
    /** The user has not set a monthly limit. */
    NO_LIMIT,

    /** Spending is comfortably inside the limit and the current pace will stay inside it. */
    ON_TRACK,

    /** Still under 80% used, but at the current daily pace the limit will be passed before month end. */
    WATCH,

    /** 80% or more of the limit is used. */
    NEAR_LIMIT,

    /** 100% or more of the limit is used. */
    OVER
}

data class BudgetStatus(
    val limit: Double,
    val spent: Double,
    /** limit - spent. Negative when the user is over the limit. */
    val remaining: Double,
    val daysInMonth: Int,
    /** Days from the 1st up to and including today. */
    val daysElapsed: Int,
    /** Days from today to the end of the month, counting today (always at least 1). */
    val daysLeft: Int,
    /** spent / limit * 100 (0 when there is no limit). */
    val percentUsed: Double,
    /** Money that can be spent each remaining day to stay inside the limit (never negative). */
    val safePerDay: Double,
    /** Month-end total if the user keeps spending at the same average daily pace. */
    val projectedTotal: Double,
    val level: BudgetLevel
)

/**
 * Parses what the user typed in the "monthly limit" box.
 * Accepts digits, commas, spaces and one decimal point (max 2 decimals).
 * Returns null for blank, zero, negative, non-numeric or absurdly large input.
 */
fun parseBudgetInput(input: String): Double? {
    val cleaned = input.trim().replace(",", "").replace(" ", "")
    if (cleaned.isEmpty()) return null
    if (!Regex("^\\d{1,10}(\\.\\d{1,2})?$").matches(cleaned)) return null
    val value = cleaned.toDoubleOrNull() ?: return null
    if (value <= 0.0 || value > MAX_BUDGET) return null
    return value
}

/**
 * Calculates where the user stands against their monthly limit for the month containing [today].
 * Safe for an empty list, a zero limit and any date (never divides by zero).
 */
fun computeBudgetStatus(expenses: List<Expense>, limit: Double, today: LocalDate): BudgetStatus {
    val month = YearMonth.from(today)
    val startEpoch = month.atDay(1).toEpochDay()
    val endEpoch = month.atEndOfMonth().toEpochDay()
    val spent = expenses.filter { it.epochDay in startEpoch..endEpoch }.sumOf { it.amount }

    val daysInMonth = month.lengthOfMonth()
    val daysElapsed = today.dayOfMonth.coerceIn(1, daysInMonth)
    val daysLeft = (daysInMonth - daysElapsed + 1).coerceAtLeast(1)

    val hasLimit = limit > 0.0
    val remaining = if (hasLimit) limit - spent else 0.0
    val percentUsed = if (hasLimit) spent / limit * 100.0 else 0.0
    val safePerDay = if (hasLimit) max(0.0, remaining) / daysLeft else 0.0
    // Pace projection: average spend per elapsed day, extended to the whole month.
    val projectedTotal = spent / daysElapsed * daysInMonth

    val level = when {
        !hasLimit -> BudgetLevel.NO_LIMIT
        percentUsed >= 100.0 -> BudgetLevel.OVER
        percentUsed >= 80.0 -> BudgetLevel.NEAR_LIMIT
        projectedTotal > limit -> BudgetLevel.WATCH
        else -> BudgetLevel.ON_TRACK
    }

    return BudgetStatus(
        limit = if (hasLimit) limit else 0.0,
        spent = spent,
        remaining = remaining,
        daysInMonth = daysInMonth,
        daysElapsed = daysElapsed,
        daysLeft = daysLeft,
        percentUsed = percentUsed,
        safePerDay = safePerDay,
        projectedTotal = projectedTotal,
        level = level
    )
}

private fun whole(symbol: String, value: Double): String {
    val rounded = value.roundToLong()
    return symbol + String.format(Locale.US, "%,d", rounded)
}

/** One-line status shown on the Home and Advisor budget cards. */
fun budgetHeadline(symbol: String, s: BudgetStatus): String = when (s.level) {
    BudgetLevel.NO_LIMIT -> "Set a monthly limit to see how much you can still spend."
    BudgetLevel.OVER -> "Over budget by ${whole(symbol, -s.remaining)}."
    else -> "${whole(symbol, s.remaining)} left of ${whole(symbol, s.limit)}."
}

/** Second line: what the user can safely spend per day, or a warning. */
fun budgetSubline(symbol: String, s: BudgetStatus): String {
    val daysText = if (s.daysLeft == 1) "today" else "the next ${s.daysLeft} days"
    return when (s.level) {
        BudgetLevel.NO_LIMIT -> "Your spending is still tracked without a limit."
        BudgetLevel.OVER -> "You have passed your limit with $daysText still to go."
        BudgetLevel.NEAR_LIMIT ->
            "Careful: ${s.percentUsed.toInt()}% used. About ${whole(symbol, s.safePerDay)} per day is safe for $daysText."
        BudgetLevel.WATCH ->
            "At your current pace you will pass the limit. Aim for ${whole(symbol, s.safePerDay)} per day for $daysText."
        BudgetLevel.ON_TRACK ->
            "You are on track. About ${whole(symbol, s.safePerDay)} per day is safe for $daysText."
    }
}

/**
 * Plain-English advice that needs no internet.
 * Used (a) as the always-visible "offline tips" card and (b) as the fallback when Gemini
 * cannot be reached, so the advisor never shows an empty or broken screen.
 *
 * @param categories this month's spending by category, biggest first.
 */
fun offlineAdvice(symbol: String, s: BudgetStatus, categories: List<CategoryStat>): String {
    if (s.level == BudgetLevel.NO_LIMIT) {
        return "Set a monthly limit and I will work out a safe daily amount for the rest of the month."
    }
    val parts = mutableListOf<String>()
    val daysText = if (s.daysLeft == 1) "today" else "the remaining ${s.daysLeft} days"
    val top = categories.firstOrNull()

    when (s.level) {
        BudgetLevel.OVER -> {
            parts += "You are ${whole(symbol, -s.remaining)} over your ${whole(symbol, s.limit)} limit."
            parts += "Try to keep $daysText to essentials only (bills, food, health)."
        }
        BudgetLevel.NEAR_LIMIT -> {
            parts += "You have used ${s.percentUsed.toInt()}% of your limit, with ${whole(symbol, s.remaining)} left."
            parts += "Spending about ${whole(symbol, s.safePerDay)} per day keeps you inside the limit for $daysText."
        }
        BudgetLevel.WATCH -> {
            parts += "You have ${whole(symbol, s.remaining)} left for $daysText."
            parts += "At your current pace you would spend about ${whole(symbol, s.projectedTotal)} this month, " +
                "which is above your ${whole(symbol, s.limit)} limit."
            parts += "Cutting back to about ${whole(symbol, s.safePerDay)} per day fixes that."
        }
        else -> {
            parts += "You have ${whole(symbol, s.remaining)} left for $daysText."
            parts += "About ${whole(symbol, s.safePerDay)} per day is a comfortable amount to spend."
        }
    }

    if (top != null && top.percentage >= 35.0 && s.level != BudgetLevel.ON_TRACK) {
        parts += "${top.category} is your biggest category (${top.percentage.toInt()}% of spending), " +
            "so that is the easiest place to save."
    }
    return parts.joinToString(" ")
}

/**
 * Gemini sometimes answers with Markdown (**bold**, bullets, headings) even when asked not to.
 * The chat bubble shows plain text, so strip the symbols and tidy the spacing.
 */
fun cleanAiText(raw: String): String {
    return raw
        .replace("**", "")
        .replace("__", "")
        .lines()
        .joinToString("\n") { line ->
            line.trimEnd()
                .replace(Regex("^\\s{0,3}#{1,6}\\s*"), "")
                .replace(Regex("^\\s*[*\\-]\\s+"), "\u2022 ")
        }
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}
