package com.kapex.spend

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JTextStyle
import java.util.Locale

private enum class CalendarPickerTarget {
    JUMP_DATE,
    RANGE_FROM,
    RANGE_TO
}

@Composable
fun CalendarScreen(
    state: AppState,
    selectedEpochDay: Long,
    onSelectEpochDay: (Long) -> Unit,
    onOpenEditor: (epochDay: Long, existing: Expense?) -> Unit
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val today = LocalDate.now()
    val todayEpoch = today.toEpochDay()
    var monthStr by rememberSaveable { mutableStateOf(YearMonth.from(LocalDate.ofEpochDay(selectedEpochDay)).toString()) }
    val ym = remember(monthStr) {
        try {
            YearMonth.parse(monthStr)
        } catch (_: Exception) {
            YearMonth.now()
        }
    }

    // Manual date input state (dd/MM/yyyy) + validation error
    var manualDateText by rememberSaveable { mutableStateOf(formatUserDate(selectedEpochDay)) }
    var manualDateError by rememberSaveable { mutableStateOf<String?>(null) }

    // Date range filter state (From date and To date)
    var rangeEnabled by rememberSaveable { mutableStateOf(false) }
    var fromText by rememberSaveable { mutableStateOf(formatUserDate(ym.atDay(1))) }
    var toText by rememberSaveable { mutableStateOf(formatUserDate(ym.atEndOfMonth())) }
    val rangeValidation = remember(fromText, toText) { validateDateRange(fromText, toText) }

    var activePickerTarget by remember { mutableStateOf<CalendarPickerTarget?>(null) }
    var showExportDialog by remember { mutableStateOf(false) }
    var fullPhotoPath by remember { mutableStateOf<String?>(null) }

    val symbol = state.currency
    val dayTotals = state.expenses.groupBy { it.epochDay }.mapValues { e -> e.value.sumOf { it.amount } }
    val len = ym.lengthOfMonth()
    val monthTotal = (1..len).sumOf { dayTotals[ym.atDay(it).toEpochDay()] ?: 0.0 }

    val activeRangeStart = if (rangeEnabled && rangeValidation.isValid) rangeValidation.from!! else ym.atDay(1)
    val activeRangeEnd = if (rangeEnabled && rangeValidation.isValid) rangeValidation.to!! else ym.atEndOfMonth()
    val rangeTotal = state.expenses
        .filter { it.epochDay in activeRangeStart.toEpochDay()..activeRangeEnd.toEpochDay() }
        .sumOf { it.amount }

    val selectedDate = LocalDate.ofEpochDay(selectedEpochDay)
    val selectedDayExpenses = state.expenses
        .filter { it.epochDay == selectedEpochDay }
        .sortedByDescending { it.id }

    fun jumpToDate(date: LocalDate) {
        onSelectEpochDay(date.toEpochDay())
        monthStr = YearMonth.from(date).toString()
        manualDateText = formatUserDate(date)
        manualDateError = null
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
                "Spending Calendar",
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

        // Date picker + manual dd/MM/yyyy jump + Date Range toggle
        SoftCard {
            Column(Modifier.padding(16.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = true,
                        onClick = { activePickerTarget = CalendarPickerTarget.JUMP_DATE },
                        leadingIcon = {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(18.dp))
                        },
                        label = { Text("Pick Date: ${formatUserDate(selectedDate)}") },
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    )
                    Spacer(Modifier.weight(1f))
                    TextButtonLabel(
                        text = "Today",
                        onClick = { jumpToDate(today) }
                    )
                }

                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DateInputField(
                        label = "Enter date (dd/MM/yyyy)",
                        value = manualDateText,
                        error = manualDateError,
                        onValueChange = { text ->
                            manualDateText = text
                            manualDateError = if (text.isNotBlank() && parseUserDate(text) == null && text.length == 10) {
                                "Invalid date (dd/MM/yyyy)"
                            } else null
                        },
                        onOpenPicker = { activePickerTarget = CalendarPickerTarget.JUMP_DATE },
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                            val parsed = parseUserDate(manualDateText)
                            if (parsed == null) {
                                manualDateError = "Invalid date (dd/MM/yyyy)"
                            } else {
                                jumpToDate(parsed)
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .padding(top = 4.dp)
                            .defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Go")
                    }
                }

                Spacer(Modifier.height(8.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
                Row(
                    Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 48.dp)
                        .clickable { rangeEnabled = !rangeEnabled }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Filter & export by date range",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Choose From and To dates",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = rangeEnabled,
                        onCheckedChange = { rangeEnabled = it }
                    )
                }

                if (rangeEnabled) {
                    Spacer(Modifier.height(8.dp))
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateInputField(
                            label = "From date",
                            value = fromText,
                            error = rangeValidation.fromError,
                            onValueChange = { fromText = it },
                            onOpenPicker = { activePickerTarget = CalendarPickerTarget.RANGE_FROM },
                            modifier = Modifier.fillMaxWidth()
                        )
                        DateInputField(
                            label = "To date",
                            value = toText,
                            error = rangeValidation.toError,
                            onValueChange = { toText = it },
                            onOpenPicker = { activePickerTarget = CalendarPickerTarget.RANGE_TO },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (rangeValidation.isValid) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Range total (${formatUserDate(activeRangeStart)} – ${formatUserDate(activeRangeEnd)}): ${money(symbol, rangeTotal)}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        PeriodHeader(
            label = ym.month.getDisplayName(JTextStyle.FULL, Locale.getDefault()) + " " + ym.year,
            onPrev = { monthStr = ym.minusMonths(1).toString() },
            onNext = { monthStr = ym.plusMonths(1).toString() }
        )

        Card(
            Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(Modifier.padding(16.dp)) {
                Text(
                    "Spent this month",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    money(symbol, monthTotal),
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer
                )
                Text(
                    "Tap any day to view entries • Dot marks days with expenses",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            listOf("Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat").forEach {
                Text(
                    it,
                    modifier = Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        val offset = ym.atDay(1).dayOfWeek.value % 7
        val rows = (offset + len + 6) / 7
        val rangeStartEpoch = activeRangeStart.toEpochDay()
        val rangeEndEpoch = activeRangeEnd.toEpochDay()

        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth()) {
                for (c in 0 until 7) {
                    val day = r * 7 + c - offset + 1
                    if (day in 1..len) {
                        val ed = ym.atDay(day).toEpochDay()
                        val inSelectedRange = rangeEnabled && rangeValidation.isValid && ed in rangeStartEpoch..rangeEndEpoch
                        DayCell(
                            modifier = Modifier.weight(1f),
                            day = day,
                            total = dayTotals[ed] ?: 0.0,
                            isToday = ed == todayEpoch,
                            isSelected = ed == selectedEpochDay,
                            inRange = inSelectedRange,
                            symbol = symbol
                        ) {
                            onSelectEpochDay(ed)
                            manualDateText = formatUserDate(ed)
                            manualDateError = null
                        }
                    } else {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        // Selected day's entries displayed directly below the calendar
        SectionTitle("Entries for ${selectedDate.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()))}")
        SoftCard {
            Column(Modifier.padding(16.dp)) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Day total",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            money(symbol, selectedDayExpenses.sumOf { it.amount }),
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Button(
                        onClick = { onOpenEditor(selectedEpochDay, null) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add")
                    }
                }

                Spacer(Modifier.height(12.dp))
                if (selectedDayExpenses.isEmpty()) {
                    Text(
                        "No expenses for this day. Tap + or Add to record one.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    selectedDayExpenses.forEachIndexed { idx, expense ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 48.dp)
                                .clickable { onOpenEditor(expense.epochDay, expense) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (expense.photoPath != null) {
                                BillPhotoThumbnail(
                                    photoPath = expense.photoPath,
                                    size = 36.dp,
                                    onClick = { fullPhotoPath = expense.photoPath }
                                )
                                Spacer(Modifier.width(8.dp))
                            }
                            Column(Modifier.weight(1f)) {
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
                                color = if (expense.amount <= 0.0) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface
                            )
                            IconButton(
                                onClick = { onOpenEditor(expense.epochDay, expense) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Edit expense",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { state.delete(expense.id) },
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete expense",
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        if (idx < selectedDayExpenses.lastIndex) {
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(80.dp))
    }

    activePickerTarget?.let { target ->
        val initial = when (target) {
            CalendarPickerTarget.JUMP_DATE -> selectedDate
            CalendarPickerTarget.RANGE_FROM -> parseUserDate(fromText) ?: ym.atDay(1)
            CalendarPickerTarget.RANGE_TO -> parseUserDate(toText) ?: ym.atEndOfMonth()
        }
        SpendLeafDatePickerDialog(
            initialDate = initial,
            onDismiss = { activePickerTarget = null },
            onDateSelected = { picked ->
                when (target) {
                    CalendarPickerTarget.JUMP_DATE -> jumpToDate(picked)
                    CalendarPickerTarget.RANGE_FROM -> fromText = formatUserDate(picked)
                    CalendarPickerTarget.RANGE_TO -> toText = formatUserDate(picked)
                }
                activePickerTarget = null
            }
        )
    }

    if (showExportDialog) {
        ExportOptionsDialog(
            rangeLabel = "${formatUserDate(activeRangeStart)} – ${formatUserDate(activeRangeEnd)}",
            onDismiss = { showExportDialog = false },
            onExportCsv = { exportAndShareCsv(context, state.expenses, symbol, activeRangeStart, activeRangeEnd) },
            onExportPdf = { exportAndSharePdf(context, state.expenses, symbol, activeRangeStart, activeRangeEnd) }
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
private fun TextButtonLabel(text: String, onClick: () -> Unit) {
    androidx.compose.material3.TextButton(
        onClick = onClick,
        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
    ) {
        Text(text)
    }
}

@Composable
private fun DayCell(
    modifier: Modifier,
    day: Int,
    total: Double,
    isToday: Boolean,
    isSelected: Boolean,
    inRange: Boolean,
    symbol: String,
    onClick: () -> Unit
) {
    val primary = MaterialTheme.colorScheme.primary
    val shape = RoundedCornerShape(10.dp)
    val bgColor = when {
        isSelected -> primary.copy(alpha = 0.22f)
        inRange -> MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
        total > 0 -> primary.copy(alpha = 0.11f)
        else -> Color.Transparent
    }
    val border = when {
        isSelected -> BorderStroke(2.dp, primary)
        isToday -> BorderStroke(1.dp, primary.copy(alpha = 0.7f))
        else -> null
    }
    Box(
        modifier
            .padding(2.dp)
            .defaultMinSize(minHeight = 56.dp)
            .clip(shape)
            .background(bgColor)
            .then(if (border != null) Modifier.border(border, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp, horizontal = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    day.toString(),
                    fontSize = 13.sp,
                    fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Normal,
                    color = MaterialTheme.colorScheme.onSurface
                )
                // Visual dot marker on every day that has recorded expenses
                if (total > 0) {
                    Box(
                        Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(primary)
                    )
                }
            }
            if (total > 0) {
                Text(
                    compactMoney(symbol, total),
                    fontSize = 10.sp,
                    color = primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Clip
                )
            }
        }
    }
}
