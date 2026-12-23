package com.afrozkhan.khanai.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class ToolExecutionResult(
    val toolName: String,
    val outputText: String,
    val citations: List<String> = emptyList(),
    val requiresInternet: Boolean = false
)

interface AiTool {
    val name: String
    suspend fun execute(input: String): ToolExecutionResult
}

object SafeCalculator {
    fun evaluate(expression: String): Double {
        return Parser(expression.replace(" ", "")).parse()
    }

    private class Parser(private val tokens: String) {
        private var pos = 0

        fun parse(): Double {
            val result = parseExpr()
            require(pos == tokens.length) { "Unexpected trailing characters" }
            return result
        }

        private fun peek(): Char? = if (pos < tokens.length) tokens[pos] else null

        private fun parseExpr(): Double {
            var value = parseTerm()
            while (peek() == '+' || peek() == '-') {
                val op = tokens[pos++]
                val rhs = parseTerm()
                value = if (op == '+') value + rhs else value - rhs
            }
            return value
        }

        private fun parseTerm(): Double {
            var value = parsePower()
            while (peek() == '*' || peek() == '/') {
                val op = tokens[pos++]
                val rhs = parsePower()
                value = if (op == '*') value * rhs else value / rhs
            }
            return value
        }

        private fun parsePower(): Double {
            var base = parseFactor()
            if (peek() == '^') {
                pos++
                val exp = parsePower()
                base = base.pow(exp)
            }
            return base
        }

        private fun parseFactor(): Double {
            return when {
                peek() == '+' -> {
                    pos++
                    parseFactor()
                }
                peek() == '-' -> {
                    pos++
                    -parseFactor()
                }
                peek() == '(' -> {
                    pos++
                    val v = parseExpr()
                    require(peek() == ')') { "Missing closing parenthesis" }
                    pos++
                    v
                }
                peek()?.isLetter() == true -> {
                    val start = pos
                    while (peek()?.isLetter() == true) pos++
                    val fn = tokens.substring(start, pos).lowercase()
                    require(peek() == '(') { "Expected '(' after function $fn" }
                    val arg = parseFactor()
                    when (fn) {
                        "sqrt" -> sqrt(arg)
                        "sin" -> sin(arg)
                        "cos" -> cos(arg)
                        "ln" -> ln(arg)
                        else -> throw IllegalArgumentException("Unsupported function: $fn")
                    }
                }
                else -> {
                    val start = pos
                    while (peek()?.isDigit() == true || peek() == '.') pos++
                    require(pos > start) { "Unexpected character at $pos" }
                    tokens.substring(start, pos).toDouble()
                }
            }
        }
    }
}

class ToolsEngine(private val context: Context) {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun isOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    fun dateTimeTool(): ToolExecutionResult {
        val now = ZonedDateTime.now()
        val formatted = now.format(DateTimeFormatter.ofPattern("EEEE, dd MMMM yyyy HH:mm:ss z"))
        return ToolExecutionResult("DateTime", "Current device date & time: $formatted")
    }

    fun calculatorTool(expression: String): ToolExecutionResult {
        return runCatching {
            val value = SafeCalculator.evaluate(expression)
            ToolExecutionResult("Calculator", "$expression = $value")
        }.getOrElse {
            ToolExecutionResult("Calculator", "Could not evaluate '$expression': ${it.message}")
        }
    }

    suspend fun webSearch(query: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            return@withContext ToolExecutionResult(
                toolName = "WebSearch",
                outputText = "Internet connection required for Web Search. Local AI inference remains fully available offline.",
                requiresInternet = true
            )
        }
        runCatching {
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = "https://html.duckduckgo.com/html/?q=$encoded"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "Mozilla/5.0 (Android 14; Mobile) KHAN-AI/1.0")
                .build()
            http.newCall(req).execute().use { resp ->
                require(resp.isSuccessful) { "Web search HTTP ${resp.code}" }
                val html = resp.body?.string().orEmpty()
                val linkRegex = Regex("""<a[^>]+class="result__a"[^>]+href="([^"]+)"[^>]*>(.*?)</a>""")
                val snippetRegex = Regex("""<a[^>]+class="result__snippet"[^>]*>(.*?)</a>""")
                val links = linkRegex.findAll(html).take(4).toList()
                val snippets = snippetRegex.findAll(html).take(4).toList()

                val citations = mutableListOf<String>()
                val sb = StringBuilder("Web search results for \"$query\":\n")
                links.forEachIndexed { idx, match ->
                    val href = match.groupValues[1]
                    val title = stripHtml(match.groupValues[2])
                    val snip = snippets.getOrNull(idx)?.groupValues?.get(1)?.let(::stripHtml).orEmpty()
                    citations.add(href)
                    sb.append("[${idx + 1}] $title — $snip ($href)\n")
                }
                ToolExecutionResult("WebSearch", sb.toString().trim(), citations, requiresInternet = true)
            }
        }.getOrElse {
            ToolExecutionResult("WebSearch", "Web search failed: ${it.message}", requiresInternet = true)
        }
    }

    suspend fun readWebpage(url: String): ToolExecutionResult = withContext(Dispatchers.IO) {
        if (!isOnline()) {
            return@withContext ToolExecutionResult(
                "WebReader",
                "Offline: internet required to fetch $url",
                requiresInternet = true
            )
        }
        runCatching {
            val req = Request.Builder().url(url).header("User-Agent", "KHAN-AI/1.0").build()
            http.newCall(req).execute().use { resp ->
                require(resp.isSuccessful) { "HTTP ${resp.code}" }
                val raw = resp.body?.string().orEmpty()
                val cleaned = stripHtml(
                    raw.replace(Regex("<script[\\s\\S]*?</script>", RegexOption.IGNORE_CASE), " ")
                        .replace(Regex("<style[\\s\\S]*?</style>", RegexOption.IGNORE_CASE), " ")
                ).take(3500)
                ToolExecutionResult("WebReader", cleaned, listOf(url), requiresInternet = true)
            }
        }.getOrElse {
            ToolExecutionResult("WebReader", "Failed to read webpage: ${it.message}", requiresInternet = true)
        }
    }

    private fun stripHtml(html: String): String =
        html.replace(Regex("<[^>]+>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace(Regex("\\s+"), " ")
            .trim()
}
