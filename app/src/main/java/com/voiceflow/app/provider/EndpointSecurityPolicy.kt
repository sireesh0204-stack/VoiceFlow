package com.voiceflow.app.provider

import java.net.InetAddress
import java.net.URI

/**
 * Pure JVM-testable security policy enforcing HTTPS/WSS for all remote endpoints
 * and redacting accidental API key echoes from error messages.
 */
object EndpointSecurityPolicy {

    private val BEARER_REGEX = Regex("(?i)Bearer\\s+[A-Za-z0-9._~+/=-]{6,}")
    private val GEMINI_KEY_REGEX = Regex("AIza[0-9A-Za-z_-]{10,}")

    fun validateBaseUrl(rawUrl: String): Result<String> {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return Result.failure(IllegalArgumentException("Base URL is empty"))
        }

        val uri = runCatching { URI(trimmed) }.getOrElse {
            return Result.failure(IllegalArgumentException("Invalid Base URL format"))
        }

        val scheme = uri.scheme?.lowercase().orEmpty()
        if (scheme != "https" && scheme != "http") {
            return Result.failure(IllegalArgumentException("Base URL must use https://"))
        }

        if (!uri.userInfo.isNullOrBlank()) {
            return Result.failure(IllegalArgumentException("Embedded credentials in Base URL are not allowed"))
        }

        val host = uri.host?.lowercase().orEmpty()
        if (host.isEmpty()) {
            return Result.failure(IllegalArgumentException("Base URL host is missing"))
        }

        if (scheme == "http" && !isLoopbackHost(host)) {
            return Result.failure(IllegalArgumentException("Insecure http:// is not allowed for remote endpoints; use https://"))
        }

        return Result.success(trimmed)
    }

    private fun isLoopbackHost(host: String): Boolean {
        val bare = host.removePrefix("[").removeSuffix("]")
        if (bare == "localhost" || bare == "127.0.0.1" || bare == "::1" || bare == "0:0:0:0:0:0:0:1") {
            return true
        }
        val loopbackNames = runCatching {
            val lo = InetAddress.getLoopbackAddress()
            val byLocal = InetAddress.getByName("localhost")
            val local = InetAddress.getLocalHost()
            setOf(
                lo.hostName.lowercase(),
                lo.canonicalHostName.lowercase(),
                byLocal.hostName.lowercase(),
                byLocal.canonicalHostName.lowercase(),
                local.hostName.lowercase(),
                local.canonicalHostName.lowercase()
            )
        }.getOrDefault(emptySet())
        return bare in loopbackNames
    }

    fun sanitizeErrorMessage(rawMessage: String?, apiKey: String?): String {
        var msg = rawMessage.orEmpty()
        val key = apiKey?.trim().orEmpty()
        if (key.length >= 6) {
            msg = msg.replace(key, "[REDACTED]")
        }
        msg = msg.replace(BEARER_REGEX, "Bearer [REDACTED]")
        msg = msg.replace(GEMINI_KEY_REGEX, "[REDACTED_KEY]")
        return msg.trim().ifBlank { "Request failed" }
    }
}
