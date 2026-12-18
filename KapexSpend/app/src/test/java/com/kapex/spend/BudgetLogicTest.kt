package com.kapex.spend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Tests for the monthly-budget maths and offline advice added in SpendLeaf 2.0. */
class BudgetLogicTest {

    private fun expense(date: LocalDate, amount: Double, category: String = "Food") =
        Expense(id = date.toEpochDay(), epochDay = date.toEpochDay(), amount = amount, category = category, note = "")

    // 18 Dec 2026: December has 31 days, 18 elapsed, 14 left (counting today).
    private val today = LocalDate.of(2026, 12, 18)
    private val expenses = listOf(
        expense(LocalDate.of(2026, 12, 1), 3000.0),
        expense(LocalDate.of(2026, 12, 10), 5500.0, "Travel"),
        expense(LocalDate.of(2026, 11, 30), 9999.0) // previous month: must be ignored
    )

    @Test
    fun parseBudgetInput_acceptsValidAmounts() {
        assertEquals(20000.0, parseBudgetInput("20000")!!, 0.001)
        assertEquals(20000.5, parseBudgetInput(" 20,000.50 ")!!, 0.001)
        assertEquals(0.5, parseBudgetInput("0.5")!!, 0.001)
    }

    @Test
    fun parseBudgetInput_rejectsBadInput() {
        assertNull(parseBudgetInput(""))
        assertNull(parseBudgetInput("   "))
        assertNull(parseBudgetInput("0"))
        assertNull(parseBudgetInput("-5"))
        assertNull(parseBudgetInput("abc"))
        assertNull(parseBudgetInput("10.123")) // more than 2 decimals
        assertNull(parseBudgetInput("1e5"))
        assertNull(parseBudgetInput("99999999999")) // over the maximum
    }

    @Test
    fun computeBudgetStatus_totalsOnlyThisMonth() {
        val s = computeBudgetStatus(expenses, 20000.0, today)
        assertEquals(8500.0, s.spent, 0.001)
        assertEquals(11500.0, s.remaining, 0.001)
        assertEquals(42.5, s.percentUsed, 0.001)
        assertEquals(31, s.daysInMonth)
        assertEquals(18, s.daysElapsed)
        assertEquals(14, s.daysLeft)
    }

    @Test
    fun computeBudgetStatus_safePerDayAndProjection() {
        val s = computeBudgetStatus(expenses, 20000.0, today)
        assertEquals(11500.0 / 14.0, s.safePerDay, 0.001)
        assertEquals(8500.0 / 18.0 * 31.0, s.projectedTotal, 0.001)
        assertEquals(BudgetLevel.ON_TRACK, s.level)
    }

    @Test
    fun computeBudgetStatus_levels() {
        assertEquals(BudgetLevel.WATCH, computeBudgetStatus(expenses, 12000.0, today).level) // 71% used but pace is too high
        assertEquals(BudgetLevel.NEAR_LIMIT, computeBudgetStatus(expenses, 10000.0, today).level) // 85% used
        assertEquals(BudgetLevel.OVER, computeBudgetStatus(expenses, 8000.0, today).level)
        assertEquals(BudgetLevel.NO_LIMIT, computeBudgetStatus(expenses, 0.0, today).level)
    }

    @Test
    fun computeBudgetStatus_overLimitHasNegativeRemainingButZeroSafeAmount() {
        val s = computeBudgetStatus(expenses, 8000.0, today)
        assertEquals(-500.0, s.remaining, 0.001)
        assertEquals(0.0, s.safePerDay, 0.001)
    }

    @Test
    fun computeBudgetStatus_emptyListAndNoLimitNeverCrash() {
        val empty = computeBudgetStatus(emptyList(), 5000.0, today)
        assertEquals(0.0, empty.spent, 0.001)
        assertEquals(5000.0 / 14.0, empty.safePerDay, 0.001)
        assertEquals(BudgetLevel.ON_TRACK, empty.level)

        val none = computeBudgetStatus(emptyList(), 0.0, today)
        assertEquals(0.0, none.safePerDay, 0.001)
        assertEquals(0.0, none.remaining, 0.001)
    }

    @Test
    fun computeBudgetStatus_monthEdges() {
        // Last day of the month: exactly one day left (today).
        assertEquals(1, computeBudgetStatus(emptyList(), 1000.0, LocalDate.of(2026, 12, 31)).daysLeft)
        // First day: the whole month is left.
        val first = computeBudgetStatus(emptyList(), 3100.0, LocalDate.of(2026, 12, 1))
        assertEquals(31, first.daysLeft)
        assertEquals(100.0, first.safePerDay, 0.001)
        // Leap-year February.
        val feb = computeBudgetStatus(emptyList(), 1000.0, LocalDate.of(2028, 2, 29))
        assertEquals(29, feb.daysInMonth)
        assertEquals(1, feb.daysLeft)
    }

    @Test
    fun offlineAdvice_matchesBudgetSituation() {
        val cats = categoryBreakdown(expenses.filter { it.epochDay >= LocalDate.of(2026, 12, 1).toEpochDay() })
        assertTrue(offlineAdvice("\u20B9", computeBudgetStatus(expenses, 10000.0, today), cats).contains("per day"))
        assertTrue(offlineAdvice("\u20B9", computeBudgetStatus(expenses, 8000.0, today), cats).contains("over"))
        assertTrue(offlineAdvice("\u20B9", computeBudgetStatus(expenses, 0.0, today), cats).contains("monthly limit"))
        // Works with no categories at all.
        assertFalse(offlineAdvice("\u20B9", computeBudgetStatus(emptyList(), 5000.0, today), emptyList()).isBlank())
    }

    @Test
    fun cleanAiText_removesMarkdown() {
        val cleaned = cleanAiText("**Hello**\n\n\n\n* Save on food\n- Cut travel\n## Tip\nDone  ")
        assertFalse(cleaned.contains("**"))
        assertFalse(cleaned.contains("#"))
        assertTrue(cleaned.contains("\u2022 Save on food"))
        assertTrue(cleaned.contains("\u2022 Cut travel"))
        assertFalse(cleaned.contains("\n\n\n"))
    }
}
