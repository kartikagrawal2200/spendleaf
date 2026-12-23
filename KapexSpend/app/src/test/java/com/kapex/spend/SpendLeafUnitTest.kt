package com.kapex.spend

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth

class SpendLeafUnitTest {

    @Test
    fun parseUserDate_validDatesAndLeapYears() {
        assertEquals(LocalDate.of(2026, 12, 17), parseUserDate("17/12/2026"))
        assertEquals(LocalDate.of(2024, 2, 29), parseUserDate(" 29/02/2024 "))
        assertEquals(LocalDate.of(2026, 1, 5), parseUserDate("05/01/2026"))
    }

    @Test
    fun parseUserDate_invalidDatesReturnNull() {
        assertNull(parseUserDate(""))
        assertNull(parseUserDate("   "))
        assertNull(parseUserDate("2026-12-17"))
        assertNull(parseUserDate("31/02/2026")) // Feb 31 never exists
        assertNull(parseUserDate("29/02/2026")) // 2026 is not a leap year
        assertNull(parseUserDate("31/04/2026")) // April has 30 days
        assertNull(parseUserDate("5/1/2026"))   // Must match dd/MM/yyyy
        assertNull(parseUserDate("not-a-date"))
    }

    @Test
    fun validateDateRange_handlesValidAndInvertedRanges() {
        val valid = validateDateRange("01/12/2026", "17/12/2026")
        assertTrue(valid.isValid)
        assertNull(valid.fromError)
        assertNull(valid.toError)

        val inverted = validateDateRange("20/12/2026", "10/12/2026")
        assertFalse(inverted.isValid)
        assertNull(inverted.fromError)
        assertNotNull(inverted.toError)

        val badFrom = validateDateRange("99/99/2026", "10/12/2026")
        assertFalse(badFrom.isValid)
        assertNotNull(badFrom.fromError)
        assertNull(badFrom.toError)
    }

    @Test
    fun computePeriodStats_emptyListDoesNotCrashOrDivideByZero() {
        val start = LocalDate.of(2026, 12, 1)
        val end = LocalDate.of(2026, 12, 31)
        val stats = computePeriodStats(emptyList(), start, end, YearMonth.of(2026, 12))

        assertEquals(0.0, stats.total, 0.001)
        assertEquals(0.0, stats.monthlyTotal, 0.001)
        assertEquals(0.0, stats.monthlyAverage, 0.001)
        assertEquals(0.0, stats.dailyAverage, 0.001)
        assertEquals(0, stats.expenseCount)
        assertEquals(0, stats.daysWithEntries)
        assertNull(stats.highestSpendDay)
        assertEquals(0.0, stats.highestSpendAmount, 0.001)
    }

    @Test
    fun computePeriodStats_calculatesTotalsMonthlyAvgDailyAvgAndHighestDay() {
        val dec1 = LocalDate.of(2026, 12, 1).toEpochDay()
        val dec5 = LocalDate.of(2026, 12, 5).toEpochDay()
        val dec10 = LocalDate.of(2026, 12, 10).toEpochDay()
        val nov28 = LocalDate.of(2026, 11, 28).toEpochDay()

        val expenses = listOf(
            Expense(1L, dec1, 620.0, "Food", "Groceries"),
            Expense(2L, dec5, 1000.0, "Bills", "Internet"),
            Expense(3L, dec5, 500.0, "Travel", "Cab"),
            Expense(4L, dec10, 980.0, "Shopping", "Jacket"),
            Expense(5L, nov28, 400.0, "Other", "Outside December")
        )

        // Filter to Dec 1..15, reference month December 2026 (31 days)
        val stats = computePeriodStats(
            allExpenses = expenses,
            startDate = LocalDate.of(2026, 12, 1),
            endDate = LocalDate.of(2026, 12, 15),
            referenceMonth = YearMonth.of(2026, 12)
        )

        // Period total = 620 + 1000 + 500 + 980 = 3100
        assertEquals(3100.0, stats.total, 0.001)
        assertEquals(3100.0, stats.monthlyTotal, 0.001)
        // Monthly average = 3100 / 31 days in December = 100.0
        assertEquals(100.0, stats.monthlyAverage, 0.001)
        // Daily average = 3100 / 3 days with entries (Dec 1, Dec 5, Dec 10)
        assertEquals(3100.0 / 3.0, stats.dailyAverage, 0.001)
        assertEquals(4, stats.expenseCount)
        assertEquals(3, stats.daysWithEntries)
        // Highest spend day is Dec 5 with 1000 + 500 = 1500
        assertEquals(LocalDate.of(2026, 12, 5), stats.highestSpendDay)
        assertEquals(1500.0, stats.highestSpendAmount, 0.001)
    }

    @Test
    fun monthlyAndCategorySeries_aggregateAccurately() {
        val jan = LocalDate.of(2026, 1, 15).toEpochDay()
        val dec = LocalDate.of(2026, 12, 3).toEpochDay()
        val expenses = listOf(
            Expense(1L, jan, 250.0, "Food", "Lunch"),
            Expense(2L, dec, 750.0, "Bills", "Power"),
            Expense(3L, dec, 250.0, "Food", "Dinner")
        )

        val monthly = monthlySpendingSeries(expenses, 2026).toMap()
        assertEquals(250.0, monthly[Month.JANUARY] ?: 0.0, 0.001)
        assertEquals(1000.0, monthly[Month.DECEMBER] ?: 0.0, 0.001)
        assertEquals(0.0, monthly[Month.JUNE] ?: 0.0, 0.001)

        val cats = categoryBreakdown(expenses)
        assertEquals(2, cats.size)
        assertEquals("Bills", cats[0].category)
        assertEquals(750.0, cats[0].amount, 0.001)
        assertEquals(60.0, cats[0].percentage, 0.01)
        assertEquals("Food", cats[1].category)
        assertEquals(500.0, cats[1].amount, 0.001)
        assertEquals(40.0, cats[1].percentage, 0.01)
    }

    @Test
    fun summarySentence_and_csvExport_useConsistentCurrency() {
        val dec1 = LocalDate.of(2026, 12, 1)
        val dec31 = LocalDate.of(2026, 12, 31)
        val expenses = listOf(
            Expense(1L, dec1.toEpochDay(), 3100.0, "Bills", "Rent, utilities")
        )
        val stats = computePeriodStats(expenses, dec1, dec31, YearMonth.of(2026, 12))
        val sentence = buildPeriodSummarySentence(DashboardPeriod.THIS_MONTH, "₹", stats, dec1, dec31)
        assertTrue(sentence.contains("₹"))
        assertTrue(sentence.contains("this month"))

        val csv = buildCsvContent(expenses, "₹", dec1, dec31)
        assertTrue(csv.contains("Date,Bill / Note,Category,Amount"))
        assertTrue(csv.contains("\"Rent, utilities\""))
        assertTrue(csv.contains("₹"))
        assertTrue(csv.contains("Total,,,"))
    }

    @Test
    fun billPhotoWithoutAmount_showsLabelAndAddsZeroToTotals() {
        val dec1 = LocalDate.of(2026, 12, 1)
        val dec31 = LocalDate.of(2026, 12, 31)
        val photoOnly = Expense(1L, dec1.toEpochDay(), 0.0, "Other", "", "/private/bill_1.jpg")
        val regular = Expense(2L, dec1.toEpochDay(), 250.0, "Food", "Lunch")

        assertEquals("Amount not added", formatExpenseAmount("₹", photoOnly))
        assertTrue(formatExpenseAmount("₹", regular).contains("250"))

        val stats = computePeriodStats(listOf(photoOnly, regular), dec1, dec31, YearMonth.of(2026, 12))
        assertEquals(250.0, stats.total, 0.001)
        assertEquals(2, stats.expenseCount)
    }

    @Test
    fun legalTexts_discloseOptionalCameraAndNoLongerDenyIt() {
        val privacyText = PRIVACY.joinToString("\n") { "${it.first}\n${it.second}" }
        val termsText = TERMS.joinToString("\n") { "${it.first}\n${it.second}" }

        assertFalse(privacyText.contains("does not require access to your contacts, location, camera"))
        assertTrue(privacyText.contains("Camera access is optional and off by default"))
        assertTrue(privacyText.contains("never uploaded"))
        assertTrue(privacyText.contains("AI Budget Advisor"))
        assertTrue(privacyText.contains("exported PDF"))
        assertTrue(termsText.contains("23 December 2026"))
        assertTrue(termsText.contains("AI Budget Advisor"))
    }

    @Test
    fun themeModeLabel_returnsReadableNames() {
        assertEquals("White", themeModeLabel(THEME_WHITE))
        assertEquals("System default", themeModeLabel(THEME_SYSTEM))
        assertEquals("Light green", themeModeLabel(THEME_LIGHT))
        assertEquals("Dark", themeModeLabel(THEME_DARK))
    }
}
