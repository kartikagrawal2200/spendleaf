package com.kapex.spend

import java.text.NumberFormat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToLong

enum class DashboardPeriod(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This week"),
    THIS_MONTH("This month"),
    CUSTOM("Custom range")
}

data class DateRangeValidation(
    val from: LocalDate?,
    val to: LocalDate?,
    val fromError: String? = null,
    val toError: String? = null
) {
    val isValid: Boolean get() = from != null && to != null && fromError == null && toError == null
}

data class PeriodStats(
    val total: Double,
    val monthlyTotal: Double,
    val monthlyAverage: Double,
    val dailyAverage: Double,
    val expenseCount: Int,
    val daysWithEntries: Int,
    val highestSpendDay: LocalDate?,
    val highestSpendAmount: Double
)

data class CategoryStat(
    val category: String,
    val amount: Double,
    val percentage: Double
)

// Use 'uuuu' with ResolverStyle.STRICT so impossible calendar dates (e.g. 31/02/2026) fail strictly.
private val STRICT_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/uuuu", Locale.US).withResolverStyle(ResolverStyle.STRICT)

private val DISPLAY_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd/MM/yyyy", Locale.US)

private val SHORT_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM", Locale.getDefault())

private val FULL_DATE_FORMATTER: DateTimeFormatter =
    DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

/**
 * Parses a date typed by the user in dd/MM/yyyy format.
 * Returns null for blank or invalid calendar dates.
 */
fun parseUserDate(input: String): LocalDate? {
    val trimmed = input.trim()
    if (trimmed.isEmpty()) return null
    return try {
        LocalDate.parse(trimmed, STRICT_DATE_FORMATTER)
    } catch (_: Exception) {
        null
    }
}

fun formatUserDate(date: LocalDate): String = date.format(DISPLAY_DATE_FORMATTER)

fun formatUserDate(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(DISPLAY_DATE_FORMATTER)

fun formatShortDate(date: LocalDate): String = date.format(SHORT_DATE_FORMATTER)

fun formatFullDate(date: LocalDate): String = date.format(FULL_DATE_FORMATTER)

/**
 * Validates both From and To manual date strings and ensures From <= To.
 */
fun validateDateRange(fromText: String, toText: String): DateRangeValidation {
    val from = parseUserDate(fromText)
    val to = parseUserDate(toText)
    val fromErr = if (from == null) "Enter valid date (dd/MM/yyyy)" else null
    var toErr = if (to == null) "Enter valid date (dd/MM/yyyy)" else null
    if (from != null && to != null && from.isAfter(to)) {
        toErr = "To date must be on or after From date"
    }
    return DateRangeValidation(from = from, to = to, fromError = fromErr, toError = toErr)
}

/**
 * Computes start/end dates and display label for non-custom dashboard periods.
 */
fun periodBoundsFor(period: DashboardPeriod, anchor: LocalDate): Pair<LocalDate, LocalDate> =
    when (period) {
        DashboardPeriod.TODAY -> anchor to anchor
        DashboardPeriod.THIS_WEEK -> {
            val start = anchor.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            start to start.plusDays(6)
        }
        DashboardPeriod.THIS_MONTH -> {
            val ym = YearMonth.from(anchor)
            ym.atDay(1) to ym.atEndOfMonth()
        }
        DashboardPeriod.CUSTOM -> anchor to anchor
    }

/**
 * Calculates period totals, monthly average (monthlyTotal / daysInMonth),
 * daily average (periodTotal / daysWithEntries), and highest-spend day.
 * Safe on empty lists (never divides by zero).
 */
fun computePeriodStats(
    allExpenses: List<Expense>,
    startDate: LocalDate,
    endDate: LocalDate,
    referenceMonth: YearMonth = YearMonth.from(endDate)
): PeriodStats {
    val startEpoch = startDate.toEpochDay()
    val endEpoch = endDate.toEpochDay()
    val inRange = if (startEpoch <= endEpoch) {
        allExpenses.filter { it.epochDay in startEpoch..endEpoch }
    } else {
        emptyList()
    }

    val total = inRange.sumOf { it.amount }

    val monthStartEpoch = referenceMonth.atDay(1).toEpochDay()
    val monthEndEpoch = referenceMonth.atEndOfMonth().toEpochDay()
    val monthlyTotal = allExpenses
        .filter { it.epochDay in monthStartEpoch..monthEndEpoch }
        .sumOf { it.amount }
    val daysInMonth = referenceMonth.lengthOfMonth().coerceAtLeast(1)
    val monthlyAverage = monthlyTotal / daysInMonth.toDouble()

    val dailyTotals = inRange.groupBy { it.epochDay }
        .mapValues { (_, items) -> items.sumOf { it.amount } }
    val daysWithEntries = dailyTotals.size
    val dailyAverage = if (daysWithEntries > 0) total / daysWithEntries.toDouble() else 0.0

    val highest = dailyTotals.maxByOrNull { it.value }
    val highestDay = highest?.key?.let { LocalDate.ofEpochDay(it) }
    val highestAmt = highest?.value ?: 0.0

    return PeriodStats(
        total = total,
        monthlyTotal = monthlyTotal,
        monthlyAverage = monthlyAverage,
        dailyAverage = dailyAverage,
        expenseCount = inRange.size,
        daysWithEntries = daysWithEntries,
        highestSpendDay = highestDay,
        highestSpendAmount = highestAmt
    )
}

/**
 * Builds one bucket per calendar day from startDate to endDate inclusive.
 */
fun dailySpendingSeries(
    expenses: List<Expense>,
    startDate: LocalDate,
    endDate: LocalDate
): List<Pair<LocalDate, Double>> {
    if (startDate.isAfter(endDate)) return emptyList()
    val byDay = expenses
        .filter { it.epochDay in startDate.toEpochDay()..endDate.toEpochDay() }
        .groupBy { it.epochDay }
        .mapValues { (_, items) -> items.sumOf { it.amount } }

    val result = mutableListOf<Pair<LocalDate, Double>>()
    var cur = startDate
    while (!cur.isAfter(endDate)) {
        result.add(cur to (byDay[cur.toEpochDay()] ?: 0.0))
        cur = cur.plusDays(1)
    }
    return result
}

/**
 * Builds 12 monthly totals (January..December) for the given year.
 */
fun monthlySpendingSeries(expenses: List<Expense>, year: Int): List<Pair<Month, Double>> {
    val byMonth = DoubleArray(12)
    expenses.forEach { expense ->
        val date = LocalDate.ofEpochDay(expense.epochDay)
        if (date.year == year) {
            byMonth[date.monthValue - 1] += expense.amount
        }
    }
    return Month.entries.map { month -> month to byMonth[month.value - 1] }
}

/**
 * Groups expenses by category with amounts and percentage share of total.
 */
fun categoryBreakdown(expenses: List<Expense>): List<CategoryStat> {
    val total = expenses.sumOf { it.amount }
    if (expenses.isEmpty() || total <= 0.0) return emptyList()
    return expenses
        .groupBy { it.category }
        .map { (cat, items) ->
            val sum = items.sumOf { it.amount }
            CategoryStat(
                category = cat,
                amount = sum,
                percentage = (sum / total) * 100.0
            )
        }
        .sortedByDescending { it.amount }
}

private fun formatWholeMoney(symbol: String, value: Double): String {
    val rounded = value.roundToLong()
    val formatted = NumberFormat.getIntegerInstance(Locale.getDefault()).format(rounded)
    return "$symbol$formatted"
}

/**
 * Generates a plain-English summary sentence above the dashboard charts.
 */
fun buildPeriodSummarySentence(
    period: DashboardPeriod,
    symbol: String,
    stats: PeriodStats,
    startDate: LocalDate,
    endDate: LocalDate
): String {
    if (stats.expenseCount == 0) {
        return when (period) {
            DashboardPeriod.TODAY -> "You have not recorded any expenses today."
            DashboardPeriod.THIS_WEEK -> "No expenses recorded for this week yet."
            DashboardPeriod.THIS_MONTH -> "No expenses recorded for this month yet."
            DashboardPeriod.CUSTOM -> "No expenses recorded between ${formatShortDate(startDate)} and ${formatShortDate(endDate)}."
        }
    }
    val totalStr = formatWholeMoney(symbol, stats.total)
    return when (period) {
        DashboardPeriod.TODAY -> {
            val noun = if (stats.expenseCount == 1) "expense" else "expenses"
            "You spent $totalStr today across ${stats.expenseCount} $noun."
        }
        DashboardPeriod.THIS_WEEK -> {
            val perDay = formatWholeMoney(symbol, stats.total / 7.0)
            "You spent $totalStr this week, about $perDay per day."
        }
        DashboardPeriod.THIS_MONTH -> {
            val daysInMonth = YearMonth.from(startDate).lengthOfMonth().coerceAtLeast(1)
            val perDay = formatWholeMoney(symbol, stats.total / daysInMonth.toDouble())
            "You spent $totalStr this month, about $perDay per day."
        }
        DashboardPeriod.CUSTOM -> {
            val spanDays = (endDate.toEpochDay() - startDate.toEpochDay() + 1).coerceAtLeast(1)
            val perDay = formatWholeMoney(symbol, stats.total / spanDays.toDouble())
            "You spent $totalStr over $spanDays ${if (spanDays == 1L) "day" else "days"}, about $perDay per day."
        }
    }
}
