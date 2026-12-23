package com.kapex.spend

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.util.Locale

/** Progress-bar colour for each budget level. All colours come from the theme, so dark mode works. */
@Composable
private fun budgetLevelColor(level: BudgetLevel): Color = when (level) {
    BudgetLevel.NO_LIMIT, BudgetLevel.ON_TRACK -> MaterialTheme.colorScheme.primary
    BudgetLevel.WATCH -> MaterialTheme.colorScheme.tertiary
    BudgetLevel.NEAR_LIMIT, BudgetLevel.OVER -> MaterialTheme.colorScheme.error
}

/**
 * Shows the monthly limit, how much is left, a progress bar and a safe amount per day.
 * Works fully offline. [onOpenAdvisor] is null on the Advisor screen itself (no extra button).
 */
@Composable
fun BudgetCard(state: AppState, onOpenAdvisor: (() -> Unit)?) {
    val symbol = state.currency
    var showDialog by remember { mutableStateOf(false) }
    // Reading state.expenses here makes the card refresh when an expense is added, edited or deleted.
    val status = computeBudgetStatus(state.expenses, state.monthlyBudget, LocalDate.now())

    SoftCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Monthly budget",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                budgetHeadline(symbol, status),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (status.level != BudgetLevel.NO_LIMIT) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { (status.percentUsed / 100.0).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp)),
                    color = budgetLevelColor(status.level),
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                budgetSubline(symbol, status),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { showDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                ) {
                    Text(if (state.monthlyBudget > 0.0) "Edit limit" else "Set limit")
                }
                if (onOpenAdvisor != null) {
                    Button(
                        onClick = onOpenAdvisor,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Ask AI advisor")
                    }
                }
            }
        }
    }

    if (showDialog) {
        BudgetLimitDialog(
            symbol = symbol,
            currentLimit = state.monthlyBudget,
            onSave = { state.updateMonthlyBudget(it); showDialog = false },
            onRemove = { state.updateMonthlyBudget(0.0); showDialog = false },
            onDismiss = { showDialog = false }
        )
    }
}

/** Dialog to type, change or remove the monthly limit. Invalid input shows an error and never crashes. */
@Composable
fun BudgetLimitDialog(
    symbol: String,
    currentLimit: Double,
    onSave: (Double) -> Unit,
    onRemove: () -> Unit,
    onDismiss: () -> Unit
) {
    var text by remember {
        mutableStateOf(
            when {
                currentLimit <= 0.0 -> ""
                currentLimit % 1.0 == 0.0 -> currentLimit.toLong().toString()
                else -> String.format(Locale.US, "%.2f", currentLimit)
            }
        )
    }
    var error by remember { mutableStateOf<String?>(null) }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Monthly spending limit") },
        text = {
            Column(
                Modifier.clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    focusManager.clearFocus()
                    keyboardController?.hide()
                }
            ) {
                Text(
                    "The most you want to spend in one month. SpendLeaf will show how much is left " +
                        "and a safe amount for each remaining day.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                OutlinedTextField(
                    value = text,
                    onValueChange = { raw ->
                        // Only digits, comma and dot; capped length. Full validation happens on Save.
                        if (raw.length <= 13 && raw.all { it.isDigit() || it == '.' || it == ',' }) {
                            text = raw
                            error = null
                        }
                    },
                    label = { Text("Limit ($symbol)") },
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { msg ->
                        { Text(msg, color = MaterialTheme.colorScheme.error) }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Decimal,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            focusManager.clearFocus()
                            keyboardController?.hide()
                        }
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (currentLimit > 0.0) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(
                        onClick = onRemove,
                        modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                    ) {
                        Text("Remove limit", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val value = parseBudgetInput(text)
                    if (value == null) {
                        error = "Enter an amount above 0 (up to 2 decimals)"
                    } else {
                        onSave(value)
                    }
                },
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Cancel")
            }
        }
    )
}
