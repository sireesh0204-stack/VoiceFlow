package com.voiceflow.app.provider

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Pure HTTPS full-article fetcher & HTML-to-article-text cleaner for Browser Reading Mode.
 * Allows VoiceFlow to summarize an entire web article (including sections scrolled off-screen)
 * with zero developer servers, falling back seamlessly to Accessibility tree text on paywalls/logins.
 */
object ArticleTextExtractor {

    const val MAX_ARTICLE_CHARS = 24_000
    const val MIN_VALID_ARTICLE_CHARS = 240
    private const val MAX_HTML_DOWNLOAD_BYTES = 1_500_000

    private val readerClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(7, TimeUnit.SECONDS)
            .readTimeout(9, TimeUnit.SECONDS)
            .build()
    }

    /**
     * Normalizes a browser address bar string (which often omits `https://`) into a validated
     * public HTTPS URL, returning null for internal pages (`chrome://`, `about:`), search queries,
     * localhost/private IPs, or non-HTTP schemes.
     */
    fun normalizeBrowserUrl(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.contains(' ') || trimmed.length > 2048) return null
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("chrome://") ||
            lower.startsWith("about:") ||
            lower.startsWith("file://") ||
            lower.startsWith("content://") ||
            lower.startsWith("javascript:") ||
            lower.startsWith("edge://") ||
            lower.startsWith("brave://") ||
            lower.startsWith("http://")
        ) {
            return null
        }

        val withScheme = if (lower.startsWith("https://")) {
            trimmed
        } else {
            // Must look like a real domain (contains a dot before first slash)
            val hostPart = trimmed.substringBefore('/').substringBefore('?').substringBefore('#')
            if (!hostPart.contains('.') || hostPart.startsWith('.') || hostPart.endsWith('.')) {
                return null
            }
            "https://$trimmed"
        }

        val validated = EndpointSecurityPolicy.validateBaseUrl(withScheme).getOrNull() ?: return null
        val host = runCatching { java.net.URI(validated).host?.lowercase(Locale.ROOT) }.getOrNull().orEmpty()
        if (host.isEmpty() || host == "localhost" || host.startsWith("127.") ||
            host.startsWith("10.") || host.startsWith("192.168.") || host.endsWith(".local")
        ) {
            return null
        }
        return validated
    }

    /**
     * Strips scripts, styles, navigation/header/footer chrome, and HTML tags to extract clean
     * readable article text. Prefers `<article>` or `<main>` content when substantive.
     */
    fun extractCleanArticleFromHtml(html: String, maxChars: Int = MAX_ARTICLE_CHARS): String {
        if (html.isBlank()) return ""

        val title = Regex("(?is)<title[^>]*>(.*?)</title>")
            .find(html)
            ?.groupValues
            ?.getOrNull(1)
            ?.let(::decodeEntities)
            ?.replace(Regex("\\s+"), " ")
            ?.trim()
            .orEmpty()

        // Strip non-content blocks first
        var cleaned = html
            .replace(Regex("(?is)<!--.*?-->"), " ")
            .replace(Regex("(?is)<(script|style|noscript|svg|canvas|iframe|template|form)[^>]*>.*?</\\1>"), " ")
            .replace(Regex("(?is)<(nav|footer|aside)[^>]*>.*?</\\1>"), " ")

        // Prefer <article> or <main> body if it has substantive text
        val articleBody = Regex("(?is)<article[^>]*>(.*?)</article>")
            .findAll(cleaned)
            .map { it.groupValues[1] }
            .joinToString("\n")
        val mainBody = if (stripTagsToText(articleBody).length >= 350) {
            articleBody
        } else {
            val mainMatch = Regex("(?is)<main[^>]*>(.*?)</main>").find(cleaned)?.groupValues?.getOrNull(1).orEmpty()
            if (stripTagsToText(mainMatch).length >= 350) mainMatch else cleaned
        }

        val bodyText = stripTagsToText(mainBody)
        if (bodyText.isBlank()) return ""

        val combined = if (title.isNotBlank() && !bodyText.startsWith(title, ignoreCase = true)) {
            "$title\n\n$bodyText"
        } else {
            bodyText
        }
        return combined.take(maxChars).trim()
    }

    private fun stripTagsToText(fragment: String): String {
        if (fragment.isBlank()) return ""
        val withBreaks = fragment
            .replace(Regex("(?is)</(p|div|h1|h2|h3|h4|h5|h6|li|blockquote|section|tr|br)>"), "\n")
            .replace(Regex("(?is)<br\\s*/?>"), "\n")
            .replace(Regex("(?is)<[^>]+>"), " ")
        val decoded = decodeEntities(withBreaks)
        return decoded
            .lines()
            .map { it.replace(Regex("[ \\t\\u00A0]+"), " ").trim() }
            .filter { it.length >= 2 }
            .joinToString("\n")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()
    }

    private fun decodeEntities(text: String): String {
        return text
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#39;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&mdash;", " - ")
            .replace("&ndash;", "-")
            .replace("&hellip;", "...")
            .replace(Regex("&#(\\d+);")) { m ->
                val cp = m.groupValues[1].toIntOrNull()
                if (cp != null && cp in 32..0x10FFFF) String(Character.toChars(cp)) else " "
            }
    }

    suspend fun fetchArticleText(rawUrl: String): String? = withContext(Dispatchers.IO) {
        val url = normalizeBrowserUrl(rawUrl) ?: return@withContext null
        runCatching {
            val request = Request.Builder()
                .url(url)
                .header(
                    "User-Agent",
                    "Mozilla/5.0 (Linux; Android 14; Mobile) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
                )
                .header("Accept", "text/html,application/xhtml+xml;q=0.9,*/*;q=0.1")
                .get()
                .build()

            readerClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return@use null
                val ct = response.header("Content-Type").orEmpty().lowercase(Locale.ROOT)
                if (ct.isNotEmpty() && !ct.contains("text/html") && !ct.contains("text/plain") && !ct.contains("xhtml")) {
                    return@use null
                }
                val body = response.body ?: return@use null
                val out = ByteArrayOutputStream(32 * 1024)
                val buf = ByteArray(16 * 1024)
                var total = 0
                body.byteStream().use { input ->
                    while (total < MAX_HTML_DOWNLOAD_BYTES) {
                        val read = input.read(buf)
                        if (read == -1) break
                        val toWrite = minOf(read, MAX_HTML_DOWNLOAD_BYTES - total)
                        out.write(buf, 0, toWrite)
                        total += toWrite
                    }
                }
                val html = out.toString(Charsets.UTF_8.name())
                val extracted = extractCleanArticleFromHtml(html)
                extracted.takeIf { it.length >= MIN_VALID_ARTICLE_CHARS }
            }
        }.getOrNull()
    }
}
