package com.kapex.spend

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import java.time.LocalDate

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val appContext = LocalContext.current.applicationContext
            val state = remember { AppState(appContext) }
            LaunchedEffect(state.restoredFromBackupOnLaunch) {
                if (state.restoredFromBackupOnLaunch) {
                    Toast.makeText(
                        appContext,
                        "Restored ${state.expenses.size} expenses from local backup.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
            KapexTheme(state.themeMode) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    MainScreen(state)
                }
            }
        }
    }
}

private data class EditorRequest(val epochDay: Long, val existing: Expense?)

@Composable
fun MainScreen(state: AppState) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var selectedCalendarEpochDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var editorRequest by remember { mutableStateOf<EditorRequest?>(null) }
    // Kept here (not inside the Advisor tab) so the conversation survives switching tabs.
    val advisorChat = remember { AdvisorChat() }

    val items: List<Pair<String, ImageVector>> = listOf(
        "Home" to Icons.Default.Home,
        "Calendar" to Icons.Default.DateRange,
        "Dashboard" to Icons.AutoMirrored.Filled.List,
        "Advisor" to Icons.Default.Star,
        "Settings" to Icons.Default.Settings
    )

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        floatingActionButton = {
            if (tab <= 2) {
                FloatingActionButton(
                    onClick = {
                        val defaultDay = if (tab == 1) selectedCalendarEpochDay else LocalDate.now().toEpochDay()
                        editorRequest = EditorRequest(defaultDay, null)
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    Icon(Icons.Default.Add, contentDescription = "Add expense")
                }
            }
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                items.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(
                        selected = tab == i,
                        onClick = { tab = i },
                        icon = { Icon(icon, contentDescription = label) },
                        label = {
                            Text(
                                label,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 11.sp
                            )
                        }
                    )
                }
            }
        }
    ) { pad ->
        Box(
            Modifier
                .padding(pad)
                .fillMaxSize()
        ) {
            when (tab) {
                0 -> HomeScreen(
                    state = state,
                    onOpenCalendar = { tab = 1 },
                    onOpenDashboard = { tab = 2 },
                    onOpenAdvisor = { tab = 3 },
                    onAddExpense = { editorRequest = EditorRequest(LocalDate.now().toEpochDay(), null) },
                    onEditExpense = { expense -> editorRequest = EditorRequest(expense.epochDay, expense) }
                )
                1 -> CalendarScreen(
                    state = state,
                    selectedEpochDay = selectedCalendarEpochDay,
                    onSelectEpochDay = { selectedCalendarEpochDay = it },
                    onOpenEditor = { day, existing -> editorRequest = EditorRequest(day, existing) }
                )
                2 -> SummaryScreen(
                    state = state,
                    onAddExpense = { editorRequest = EditorRequest(LocalDate.now().toEpochDay(), null) },
                    onEditExpense = { expense -> editorRequest = EditorRequest(expense.epochDay, expense) }
                )
                3 -> AdvisorScreen(state = state, chat = advisorChat)
                else -> SettingsScreen(state)
            }
        }
    }

    editorRequest?.let { req ->
        ExpenseEditorSheet(
            state = state,
            initialEpochDay = req.epochDay,
            existing = req.existing,
            onDismiss = { editorRequest = null }
        )
    }
}
