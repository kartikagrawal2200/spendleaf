package com.kapex.spend

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

private enum class CustomRangeTarget {
    FROM,
    TO
}

// Accessible palette distinct in both light and dark modes
private val CATEGORY_COLORS = listOf(
    Color(0xFF0B7A5E),
    Color(0xFF2EC07A),
    Color(0xFF2E86AB),
    Color(0xFFF18F01),
    Color(0xFFC73E1D),
    Color(0xFF7A5AF8),
    Color(0xFF6B7C74)
)

@Composable
fun SummaryScreen(
    state: AppState,
    onAddExpense: () -> Unit,
    onEditExpense: (Expense) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val symbol = state.currency
    val today = LocalDate.now()

    var selectedPeriodName by rememberSaveable { mutableStateOf(DashboardPeriod.THIS_MONTH.name) }
    val period = DashboardPeriod.valueOf(selectedPeriodName)
    var anchorEpoch by rememberSaveable { mutableLongStateOf(today.toEpochDay()) }
    val anchorDate = LocalDate.ofEpochDay(anchorEpoch)

    var customFromText by rememberSaveable { mutableStateOf(formatUserDate(today.withDayOfMonth(1))) }
    var customToText by rememberSaveable { mutableStateOf(formatUserDate(today)) }
    val customValidation = remember(customFromText, customToText) { validateDateRange(customFromText, customToText) }
    var pickerTarget by remember { mutableStateOf<CustomRangeTarget?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var fullPhotoPath by remember { mutableStateOf<String?>(null) }

    val (startDate, endDate) = if (period == DashboardPeriod.CUSTOM) {
        if (customValidation.isValid) {
            customValidation.from!! to customValidation.to!!
        } else {
            today to today
        }
    } else {
        periodBoundsFor(period, anchorDate)
    }

    val referenceMonth = YearMonth.from(endDate)
    val stats = computePeriodStats(state.expenses, startDate, endDate, referenceMonth)

    val inRangeBills = state.expenses
        .filter { it.epochDay in startDate.toEpochDay()..endDate.toEpochDay() }
        .sortedWith(compareByDescending<Expense> { it.epochDay }.thenByDescending { it.id })

    val dailyData = dailySpendingSeries(state.expenses, startDate, endDate)
    val monthlyData = monthlySpendingSeries(state.expenses, endDate.year)
    val categoryStats = categoryBreakdown(inRangeBills)

    fun shiftAnchor(delta: Long) {
        val next = when (period) {
            DashboardPeriod.TODAY -> anchorDate.plusDays(delta)
            DashboardPeriod.THIS_WEEK -> anchorDate.plusWeeks(delta)
            DashboardPeriod.THIS_MONTH -> anchorDate.plusMonths(delta)
            DashboardPeriod.CUSTOM -> anchorDate
        }
        anchorEpoch = next.toEpochDay()
    }

    val periodRangeLabel = when (period) {
        DashboardPeriod.TODAY -> formatFullDate(startDate)
        DashboardPeriod.THIS_WEEK -> "${formatShortDate(startDate)} – ${formatFullDate(endDate)}"
        DashboardPeriod.THIS_MONTH -> startDate.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
        DashboardPeriod.CUSTOM -> "${formatUserDate(startDate)} – ${formatUserDate(endDate)}"
    }

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                focusManager.clearFocus()
                keyboardController?.hide()
            }
            .padding(16.dp)
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Dashboard",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f)
            )
            OutlinedButton(
                onClick = { showExportDialog = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Export")
            }
        }

        Spacer(Modifier.height(12.dp))

        // Period selector: Today, This week, This month, Custom range
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(DashboardPeriod.entries) { p ->
                FilterChip(
                    selected = period == p,
                    onClick = { selectedPeriodName = p.name },
                    label = { Text(p.label) },
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (period == DashboardPeriod.CUSTOM) {
            SoftCard {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Custom Date Range",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    DateInputField(
                        label = "From date",
                        value = customFromText,
                        error = customValidation.fromError,
                        onValueChange = { customFromText = it },
                        onOpenPicker = { pickerTarget = CustomRangeTarget.FROM },
                        modifier = Modifier.fillMaxWidth()
                    )
                    DateInputField(
                        label = "To date",
                        value = customToText,
                        error = customValidation.toError,
                        onValueChange = { customToText = it },
                        onOpenPicker = { pickerTarget = CustomRangeTarget.TO },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        } else {
            PeriodHeader(
                label = periodRangeLabel,
                onPrev = { shiftAnchor(-1) },
                onNext = { shiftAnchor(1) }
            )
        }

        Spacer(Modifier.height(8.dp))

        // Top KPI cards: Total spent, Monthly average, Daily average, Number of expenses, Highest-spend day
        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.padding(20.dp)) {
                Text(
                    "Total spent",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    money(symbol, stats.total),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    periodRangeLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Monthly average",
                value = money(symbol, stats.monthlyAverage),
                hint = "${referenceMonth.lengthOfMonth()} days"
            )
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Daily average",
                value = money(symbol, stats.dailyAverage),
                hint = "${stats.daysWithEntries} active ${if (stats.daysWithEntries == 1) "day" else "days"}"
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Number of expenses",
                value = stats.expenseCount.toString(),
                hint = "Entries in period"
            )
            KpiCard(
                modifier = Modifier.weight(1f),
                label = "Highest-spend day",
                value = if (stats.highestSpendDay != null) money(symbol, stats.highestSpendAmount) else "—",
                hint = stats.highestSpendDay?.let { formatFullDate(it) } ?: "No expenses"
            )
        }

        Spacer(Modifier.height(16.dp))

        // Short plain-English sentence above the charts summarising the period
        SoftCard {
            Text(
                buildPeriodSummarySentence(period, symbol, stats, startDate, endDate),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(16.dp)
            )
        }

        if (inRangeBills.isEmpty()) {
            Spacer(Modifier.height(16.dp))
            SoftCard {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "No expenses for this period. Tap + to add one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(
                        onClick = onAddExpense,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add Expense")
                    }
                }
            }
        } else {
            // 1. Daily spending bar chart
            SectionTitle("Daily spending bar chart")
            DailySpendingBarChartCard(dailyData = dailyData, symbol = symbol)

            // 2. Category donut chart
            SectionTitle("Category breakdown")
            CategoryDonutChartCard(categories = categoryStats, total = stats.total, symbol = symbol)
        }

        // 3. Monthly trend line chart (kept visible for the active year even if selected day/week is empty)
        SectionTitle("Monthly trend (${endDate.year})")
        MonthlyTrendLineChartCard(monthlyData = monthlyData, year = endDate.year, symbol = symbol)

        // Bill list table: Date | Bill / Note | Amount, sorted newest first; tap to edit or delete
        SectionTitle("Bill list")
        SoftCard {
            if (inRangeBills.isEmpty()) {
                Text(
                    "No bills recorded for this period.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp)
                )
            } else {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Text(
                        "Date",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(86.dp)
                    )
                    Text(
                        "Bill / Note",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "Amount",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                inRangeBills.forEachIndexed { idx, expense ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 48.dp)
                            .clickable { onEditExpense(expense) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            formatUserDate(expense.epochDay),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.width(if (expense.photoPath != null) 68.dp else 86.dp)
                        )
                        if (expense.photoPath != null) {
                            BillPhotoThumbnail(
                                photoPath = expense.photoPath,
                                size = 34.dp,
                                onClick = { fullPhotoPath = expense.photoPath }
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        Column(Modifier.weight(1f).padding(end = 8.dp)) {
                            Text(
                                expense.note.ifBlank { if (expense.photoPath != null) "Bill photo" else expense.category },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (expense.note.isNotBlank() || expense.photoPath != null) {
                                Text(
                                    expense.category,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Text(
                            formatExpenseAmount(symbol, expense),
                            style = if (expense.amount <= 0.0) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodyMedium,
                            fontWeight = if (expense.amount <= 0.0) FontWeight.Medium else FontWeight.SemiBold,
                            color = if (expense.amount <= 0.0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                        )
                    }
                    if (idx < inRangeBills.lastIndex) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    }
                }
            }
        }

        // Bottom summary card
        SectionTitle("Period & month summary")
        SoftCard {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SummaryRow(
                    label = "Monthly total (${referenceMonth.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault()))})",
                    value = money(symbol, stats.monthlyTotal)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SummaryRow(
                    label = "Monthly average (total / ${referenceMonth.lengthOfMonth()} days)",
                    value = money(symbol, stats.monthlyAverage)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SummaryRow(
                    label = "Daily average (total / ${stats.daysWithEntries} active days)",
                    value = money(symbol, stats.dailyAverage)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                SummaryRow(
                    label = "Selected period total",
                    value = money(symbol, stats.total),
                    highlight = true
                )
            }
        }

        Spacer(Modifier.height(80.dp))
    }

    pickerTarget?.let { target ->
        val initial = when (target) {
            CustomRangeTarget.FROM -> parseUserDate(customFromText) ?: today.withDayOfMonth(1)
            CustomRangeTarget.TO -> parseUserDate(customToText) ?: today
        }
        SpendLeafDatePickerDialog(
            initialDate = initial,
            onDismiss = { pickerTarget = null },
            onDateSelected = { picked ->
                when (target) {
                    CustomRangeTarget.FROM -> customFromText = formatUserDate(picked)
                    CustomRangeTarget.TO -> customToText = formatUserDate(picked)
                }
                pickerTarget = null
            }
        )
    }

    if (showExportDialog) {
        ExportOptionsDialog(
            rangeLabel = "${formatUserDate(startDate)} – ${formatUserDate(endDate)}",
            onDismiss = { showExportDialog = false },
            onExportCsv = { exportAndShareCsv(context, state.expenses, symbol, startDate, endDate) },
            onExportPdf = { exportAndSharePdf(context, state.expenses, symbol, startDate, endDate) }
        )
    }

    fullPhotoPath?.let { path ->
        FullPhotoDialog(
            photoPath = path,
            onDismiss = { fullPhotoPath = null }
        )
    }
}

@Composable
private fun KpiCard(modifier: Modifier, label: String, value: String, hint: String) {
    SoftCard(modifier) {
        Column(Modifier.padding(14.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(4.dp))
            Text(
                value,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String, highlight: Boolean = false) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = if (highlight) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = if (highlight) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.weight(1f).padding(end = 8.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.titleSmall,
            color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun DailySpendingBarChartCard(
    dailyData: List<Pair<LocalDate, Double>>,
    symbol: String
) {
    var selectedIdx by remember(dailyData) {
        mutableIntStateOf(dailyData.indexOfLast { it.second > 0.0 }.coerceAtLeast(0))
    }
    val primary = MaterialTheme.colorScheme.primary
    val accent = MaterialTheme.colorScheme.secondary
    val track = MaterialTheme.colorScheme.surfaceVariant
    val maxVal = (dailyData.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)

    SoftCard {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Daily Spending ($symbol)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                ChartLegendItem(color = primary, label = "Daily total ($symbol)")
            }

            Spacer(Modifier.height(6.dp))
            if (dailyData.isNotEmpty()) {
                val (selDate, selAmount) = dailyData[selectedIdx.coerceIn(0, dailyData.lastIndex)]
                Text(
                    "Selected: ${formatFullDate(selDate)} — ${money(symbol, selAmount)} (tap any bar)",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = primary
                )
            }

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
                // Y-axis scale labels with currency symbol
                Column(
                    Modifier
                        .height(150.dp)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(compactMoney(symbol, maxVal), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(compactMoney(symbol, maxVal / 2.0), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${symbol}0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                // Horizontally scrollable bar columns so every date and value label stays legible
                Row(
                    Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    dailyData.forEachIndexed { idx, (date, amount) ->
                        val isSelected = idx == selectedIdx
                        val barFraction = (amount / maxVal).toFloat().coerceIn(0f, 1f)
                        Column(
                            Modifier
                                .width(44.dp)
                                .clickable { selectedIdx = idx },
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                if (amount > 0.0) compactMoney(symbol, amount) else "",
                                fontSize = 9.sp,
                                color = if (isSelected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                maxLines = 1
                            )
                            Spacer(Modifier.height(2.dp))
                            Box(
                                Modifier
                                    .width(24.dp)
                                    .height(128.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(track.copy(alpha = 0.55f)),
                                contentAlignment = Alignment.BottomCenter
                            ) {
                                if (barFraction > 0f) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .height((128f * barFraction).coerceAtLeast(4f).dp)
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(if (isSelected) accent else primary)
                                    )
                                }
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                date.format(DateTimeFormatter.ofPattern("d/M", Locale.getDefault())),
                                fontSize = 10.sp,
                                color = if (isSelected) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "X-axis: Date (d/M)  •  Y-axis: Amount ($symbol)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MonthlyTrendLineChartCard(
    monthlyData: List<Pair<Month, Double>>,
    year: Int,
    symbol: String
) {
    val primary = MaterialTheme.colorScheme.primary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val maxVal = (monthlyData.maxOfOrNull { it.second } ?: 0.0).coerceAtLeast(1.0)
    var selectedMonthIdx by remember(year) { mutableIntStateOf(LocalDate.now().monthValue - 1) }

    SoftCard {
        Column(Modifier.padding(16.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Monthly Total Trend ($symbol)",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                ChartLegendItem(color = primary, label = "$year monthly ($symbol)")
            }

            Spacer(Modifier.height(6.dp))
            val (selMonth, selTotal) = monthlyData[selectedMonthIdx.coerceIn(0, monthlyData.lastIndex)]
            Text(
                "${selMonth.getDisplayName(JTextStyle.FULL, Locale.getDefault())} $year: ${money(symbol, selTotal)} (tap a point)",
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = primary
            )

            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(
                    Modifier
                        .height(140.dp)
                        .padding(end = 8.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(compactMoney(symbol, maxVal), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(compactMoney(symbol, maxVal / 2.0), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text("${symbol}0", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }

                Column(Modifier.weight(1f)) {
                    // Value labels row above points
                    Row(Modifier.fillMaxWidth()) {
                        monthlyData.forEachIndexed { idx, (_, value) ->
                            Text(
                                if (value > 0.0) compactMoney(symbol, value) else "",
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                fontSize = 8.sp,
                                color = if (idx == selectedMonthIdx) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }

                    Canvas(
                        Modifier
                            .fillMaxWidth()
                            .height(120.dp)
                            .pointerInput(monthlyData) {
                                detectTapGestures { offset ->
                                    val step = size.width / monthlyData.size.toFloat()
                                    val idx = (offset.x / step).toInt().coerceIn(0, monthlyData.lastIndex)
                                    selectedMonthIdx = idx
                                }
                            }
                    ) {
                        val n = monthlyData.size
                        val stepX = size.width / n.toFloat()
                        val padY = 12.dp.toPx()
                        val usableH = (size.height - padY * 2f).coerceAtLeast(1f)

                        // Horizontal reference grid lines
                        listOf(0f, 0.5f, 1f).forEach { frac ->
                            val y = padY + usableH * (1f - frac)
                            drawLine(gridColor.copy(alpha = 0.45f), Offset(0f, y), Offset(size.width, y), strokeWidth = 1.dp.toPx())
                        }

                        val pts = monthlyData.mapIndexed { i, (_, v) ->
                            val x = stepX * i + stepX / 2f
                            val y = padY + usableH * (1f - (v / maxVal).toFloat().coerceIn(0f, 1f))
                            Offset(x, y)
                        }

                        val fillPath = Path().apply {
                            if (pts.isNotEmpty()) {
                                moveTo(pts.first().x, size.height - padY)
                                pts.forEach { lineTo(it.x, it.y) }
                                lineTo(pts.last().x, size.height - padY)
                                close()
                            }
                        }
                        drawPath(fillPath, color = primary.copy(alpha = 0.14f))

                        val linePath = Path().apply {
                            pts.forEachIndexed { idx, pt ->
                                if (idx == 0) moveTo(pt.x, pt.y) else lineTo(pt.x, pt.y)
                            }
                        }
                        drawPath(linePath, color = primary, style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round))

                        pts.forEachIndexed { idx, pt ->
                            val r = if (idx == selectedMonthIdx) 6.dp.toPx() else 4.dp.toPx()
                            drawCircle(color = primary, radius = r, center = pt)
                        }
                    }

                    Row(Modifier.fillMaxWidth()) {
                        monthlyData.forEachIndexed { idx, (month, _) ->
                            Text(
                                month.getDisplayName(JTextStyle.NARROW, Locale.getDefault()),
                                modifier = Modifier.weight(1f),
                                textAlign = TextAlign.Center,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (idx == selectedMonthIdx) FontWeight.Bold else FontWeight.Normal,
                                color = if (idx == selectedMonthIdx) primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
            Text(
                "X-axis: Month (J–D)  •  Y-axis: Monthly Total ($symbol)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CategoryDonutChartCard(
    categories: List<CategoryStat>,
    total: Double,
    symbol: String
) {
    if (categories.isEmpty() || total <= 0.0) return
    val surfaceColor = MaterialTheme.colorScheme.surfaceContainerLow

    SoftCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Spending by Category ($symbol)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Share (%) and amount ($symbol) per category",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(16.dp))

            Box(
                Modifier
                    .fillMaxWidth()
                    .height(170.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(Modifier.size(160.dp)) {
                    val strokeW = 28.dp.toPx()
                    val diameter = size.minDimension - strokeW
                    val topLeft = Offset(strokeW / 2f, strokeW / 2f)
                    val arcSize = Size(diameter, diameter)
                    var startAngle = -90f
                    categories.forEachIndexed { index, stat ->
                        val sweep = ((stat.amount / total).toFloat() * 360f).coerceAtLeast(1f)
                        val color = CATEGORY_COLORS[index % CATEGORY_COLORS.size]
                        drawArc(
                            color = color,
                            startAngle = startAngle,
                            sweepAngle = sweep,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = strokeW, cap = StrokeCap.Butt)
                        )
                        startAngle += sweep
                    }
                    // Subtle inner cutout separator ring
                    drawCircle(color = surfaceColor, radius = (diameter - strokeW) / 2f)
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        "Total",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        compactMoney(symbol, total),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            // Legend listing each category with amount and percentage
            categories.forEachIndexed { index, stat ->
                val color = CATEGORY_COLORS[index % CATEGORY_COLORS.size]
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(color)
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        stat.category,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "${money(symbol, stat.amount)} (${String.format(Locale.US, "%.1f%%", stat.percentage)})",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

@Composable
private fun ChartLegendItem(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
