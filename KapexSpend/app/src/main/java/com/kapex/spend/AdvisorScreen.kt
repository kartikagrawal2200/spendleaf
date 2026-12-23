package com.kapex.spend

import android.os.Handler
import android.os.Looper
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.YearMonth

/** One bubble in the advisor chat. [offline] marks answers calculated on the phone (AI unreachable). */
data class ChatMessage(val fromUser: Boolean, val text: String, val offline: Boolean = false)

/**
 * Holds the chat so it survives switching between bottom-navigation tabs.
 * Network work runs on a plain background thread; results are posted back to the main thread,
 * so there is no extra coroutine/library dependency and the UI never freezes.
 */
class AdvisorChat {
    val messages = mutableStateListOf<ChatMessage>()
    var loading by mutableStateOf(false)
        private set

    private var wokeUp = false
    private val mainHandler = Handler(Looper.getMainLooper())

    /** Wakes a sleeping free-tier server once per app launch so the first answer is quicker. */
    fun wakeUpServerOnce() {
        if (wokeUp || !AiClient.isConfigured()) return
        wokeUp = true
        Thread { AiClient.wakeUp() }.start()
    }

    /** Sends [question] to the AI. If the AI cannot be reached, shows an offline estimate instead. */
    fun ask(question: String, state: AppState) {
        val q = question.trim().take(MAX_QUESTION_CHARS)
        if (q.isEmpty() || loading) return

        // Take a snapshot of everything on the main thread; the background thread only uses copies.
        val today = LocalDate.now()
        val expenses = state.expenses.toList()
        val status = computeBudgetStatus(expenses, state.monthlyBudget, today)
        val monthStart = today.withDayOfMonth(1).toEpochDay()
        val monthEnd = YearMonth.from(today).atEndOfMonth().toEpochDay()
        val categories = categoryBreakdown(expenses.filter { it.epochDay in monthStart..monthEnd })
        val symbol = state.currency
        val ctx = AdviceContext(symbol, monthLabelEnglish(today), status, categories)
        val history = messages.filter { !it.offline }.map { ChatTurn(it.fromUser, it.text) }
        val installId = state.installId

        messages.add(ChatMessage(fromUser = true, text = q))
        loading = true

        Thread {
            val result = AiClient.requestAdvice(ctx, q, history, installId)
            mainHandler.post {
                val aiText = (result as? AiResult.Success)?.text?.let { cleanAiText(it) }.orEmpty()
                if (aiText.isNotEmpty()) {
                    messages.add(ChatMessage(fromUser = false, text = aiText))
                } else {
                    messages.add(
                        ChatMessage(
                            fromUser = false,
                            text = offlineAdvice(symbol, status, categories),
                            offline = true
                        )
                    )
                }
                loading = false
            }
        }.start()
    }
}

private val SUGGESTIONS = listOf(
    "How should I spend the rest of this month?",
    "Where can I cut back?",
    "Am I on track?"
)

// Number of fixed items above the chat messages in the list (header, budget, tips, consent/chips).
private const val FIXED_ITEMS = 4

@Composable
fun AdvisorScreen(state: AppState, chat: AdvisorChat) {
    val listState = rememberLazyListState()
    var input by rememberSaveable { mutableStateOf("") }
    val symbol = state.currency
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current

    fun hideKeyboard() {
        focusManager.clearFocus()
        keyboardController?.hide()
    }

    // Offline tips are recalculated whenever expenses or the limit change.
    val today = LocalDate.now()
    val status = computeBudgetStatus(state.expenses, state.monthlyBudget, today)
    val monthStart = today.withDayOfMonth(1).toEpochDay()
    val monthEnd = YearMonth.from(today).atEndOfMonth().toEpochDay()
    val categories = categoryBreakdown(state.expenses.filter { it.epochDay in monthStart..monthEnd })

    LaunchedEffect(state.aiConsent) {
        if (state.aiConsent) chat.wakeUpServerOnce()
    }

    // Scroll to the newest message (or the loading bubble) whenever the conversation changes.
    LaunchedEffect(chat.messages.size, chat.loading) {
        if (chat.messages.isNotEmpty()) {
            val last = FIXED_ITEMS + chat.messages.size + (if (chat.loading) 1 else 0) - 1
            listState.animateScrollToItem(last)
        }
    }

    fun send(text: String) {
        if (chat.loading || text.isBlank()) return
        chat.ask(text, state)
        input = ""
        hideKeyboard()
    }

    Column(
        Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { hideKeyboard() }
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                Column {
                    Text(
                        "AI Budget Advisor",
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        "Ask how to use the money you have left this month. General budgeting tips, not financial advice.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            item { BudgetCard(state = state, onOpenAdvisor = null) }
            item {
                SoftCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            "Quick tips (works offline)",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            offlineAdvice(symbol, status, categories),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
            item {
                if (!state.aiConsent) {
                    ConsentCard(onAllow = { state.updateAiConsent(true) })
                } else {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SUGGESTIONS.forEach { s ->
                            SuggestionChip(
                                onClick = { send(s) },
                                enabled = !chat.loading,
                                label = { Text(s) },
                                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
                            )
                        }
                    }
                }
            }
            items(chat.messages) { msg -> MessageBubble(msg) }
            if (chat.loading) {
                item { LoadingBubble() }
            }
        }

        if (state.aiConsent) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { if (it.length <= MAX_QUESTION_CHARS) input = it },
                        placeholder = { Text("Ask about your budget") },
                        maxLines = 3,
                        shape = RoundedCornerShape(16.dp),
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Text,
                            imeAction = ImeAction.Send
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = { send(input) },
                            onDone = { hideKeyboard() }
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    Spacer(Modifier.width(8.dp))
                    val canSend = input.isNotBlank() && !chat.loading
                    IconButton(
                        onClick = { send(input) },
                        enabled = canSend,
                        modifier = Modifier.size(48.dp)
                    ) {
                        Icon(
                            Icons.AutoMirrored.Filled.Send,
                            contentDescription = "Send question",
                            tint = if (canSend) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        )
                    }
                }
            }
        }
    }
}

/** First-use explanation. AI advice stays off until the user taps Allow (and can be turned off in Settings). */
@Composable
private fun ConsentCard(onAllow: () -> Unit) {
    SoftCard {
        Column(Modifier.padding(16.dp)) {
            Text(
                "Turn on AI advice?",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "AI advice is optional and needs the internet. When you ask a question, SpendLeaf sends your " +
                    "budget summary (limit, total spent, days left and spending per category) and the question " +
                    "you type to our server, which asks Google Gemini for a reply. Your bill notes are never sent. " +
                    "On Google's free service, submitted text may be reviewed by people and used to improve Google " +
                    "products, so please do not type personal details. For ages 18 and over. " +
                    "You can switch this off any time in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Button(
                onClick = onAllow,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.defaultMinSize(minHeight = 48.dp)
            ) {
                Text("Allow AI advice")
            }
        }
    }
}

@Composable
private fun MessageBubble(msg: ChatMessage) {
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = if (msg.fromUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Column(horizontalAlignment = if (msg.fromUser) Alignment.End else Alignment.Start) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (msg.fromUser) MaterialTheme.colorScheme.primaryContainer
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.widthIn(max = 300.dp)
            ) {
                Text(
                    msg.text,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (msg.fromUser) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(12.dp)
                )
            }
            if (msg.offline) {
                Text(
                    "AI unavailable right now. Offline estimate shown.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp)
                )
            }
        }
    }
}

@Composable
private fun LoadingBubble() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Text(
            "Thinking... the first answer can take up to a minute.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
