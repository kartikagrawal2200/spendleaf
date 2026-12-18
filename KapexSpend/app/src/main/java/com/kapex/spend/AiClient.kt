package com.kapex.spend

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/*
 * Talks to the small SpendLeaf AI backend (see the spendleaf-ai-backend folder).
 * The Gemini API key lives ONLY on that backend, never inside this app.
 *
 * Uses the platform's HttpURLConnection, so no extra internet library is added.
 * Every call is blocking: always call it from a background thread, never the UI thread.
 * No function here throws: all problems come back as AiResult.Failure so the UI can
 * fall back to offlineAdvice().
 */

/** One earlier message, sent so the AI can follow the conversation. */
data class ChatTurn(val fromUser: Boolean, val text: String)

/** Only these summary numbers leave the device. Bill notes are never included. */
data class AdviceContext(
    val symbol: String,
    val monthLabel: String,
    val status: BudgetStatus,
    val categories: List<CategoryStat>
)

sealed class AiResult {
    data class Success(val text: String) : AiResult()
    data class Failure(val reason: String) : AiResult()
}

/** e.g. "December 2026" (English on purpose: the backend prompt is English). */
fun monthLabelEnglish(date: LocalDate): String =
    date.month.getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + date.year

object AiClient {
    private const val CONNECT_TIMEOUT_MS = 15_000

    // A free Render server needs about a minute to wake up after being idle, so wait a bit longer.
    private const val READ_TIMEOUT_MS = 75_000
    private const val MAX_RESPONSE_CHARS = 20_000
    private const val MAX_CATEGORIES_SENT = 6
    private const val MAX_HISTORY_TURNS = 6

    /** False when the build has no backend address, in which case the app stays fully offline. */
    fun isConfigured(): Boolean = BuildConfig.AI_BASE_URL.startsWith("https://")

    /**
     * Fire-and-forget request that wakes a sleeping free-tier server so the user's first real
     * question is not slow. Result is ignored. Call from a background thread.
     */
    fun wakeUp() {
        if (!isConfigured()) return
        try {
            val conn = open("/health", "GET")
            conn.responseCode // forces the request; the body is not needed
            conn.disconnect()
        } catch (_: Exception) {
            // Ignored on purpose: this is only a warm-up.
        }
    }

    /** Asks the backend for advice. Blocking. Call from a background thread. */
    fun requestAdvice(
        ctx: AdviceContext,
        question: String,
        history: List<ChatTurn>,
        installId: String
    ): AiResult {
        if (!isConfigured()) return AiResult.Failure("not_configured")
        return try {
            val body = buildRequestJson(ctx, question, history, installId).toString()
            val conn = open("/v1/advice", "POST")
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { readCapped(it) }.orEmpty()
            conn.disconnect()

            if (code !in 200..299) {
                return AiResult.Failure(if (code == 429) "rate_limited" else "http_$code")
            }
            val reply = JSONObject(text).optString("reply", "").trim()
            if (reply.isEmpty()) AiResult.Failure("empty_reply") else AiResult.Success(reply)
        } catch (e: Exception) {
            AiResult.Failure(e.javaClass.simpleName)
        }
    }

    private fun open(path: String, method: String): HttpURLConnection {
        val base = BuildConfig.AI_BASE_URL.trimEnd('/')
        val conn = URL(base + path).openConnection() as HttpURLConnection
        conn.requestMethod = method
        conn.connectTimeout = CONNECT_TIMEOUT_MS
        conn.readTimeout = READ_TIMEOUT_MS
        conn.setRequestProperty("Accept", "application/json")
        conn.setRequestProperty("User-Agent", "SpendLeaf/${Brand.VERSION}")
        // Optional shared token. It is NOT a secret (anyone can unpack an APK) but it stops casual scripts.
        if (BuildConfig.AI_APP_TOKEN.isNotEmpty()) {
            conn.setRequestProperty("X-App-Token", BuildConfig.AI_APP_TOKEN)
        }
        return conn
    }

    private fun readCapped(reader: java.io.Reader): String {
        val sb = StringBuilder()
        val buf = CharArray(2048)
        while (sb.length < MAX_RESPONSE_CHARS) {
            val n = reader.read(buf)
            if (n < 0) break
            sb.append(buf, 0, n)
        }
        return sb.toString()
    }

    private fun round2(v: Double): Double = Math.round(v * 100.0) / 100.0

    /** Builds the JSON sent to the backend. Numbers only, plus the user's typed question. */
    internal fun buildRequestJson(
        ctx: AdviceContext,
        question: String,
        history: List<ChatTurn>,
        installId: String
    ): JSONObject {
        val s = ctx.status
        val cats = JSONArray()
        ctx.categories.take(MAX_CATEGORIES_SENT).forEach {
            cats.put(JSONObject().put("name", it.category).put("amount", round2(it.amount)))
        }
        val turns = JSONArray()
        history.takeLast(MAX_HISTORY_TURNS).forEach {
            turns.put(
                JSONObject()
                    .put("role", if (it.fromUser) "user" else "model")
                    .put("text", it.text.take(600))
            )
        }
        return JSONObject()
            .put("installId", installId)
            .put("currency", ctx.symbol)
            .put("month", ctx.monthLabel)
            .put("limit", round2(s.limit))
            .put("spent", round2(s.spent))
            .put("remaining", round2(s.remaining))
            .put("daysLeft", s.daysLeft)
            .put("daysInMonth", s.daysInMonth)
            .put("safePerDay", round2(s.safePerDay))
            .put("projectedTotal", round2(s.projectedTotal))
            .put("categories", cats)
            .put("history", turns)
            .put("question", question.take(MAX_QUESTION_CHARS))
    }
}
