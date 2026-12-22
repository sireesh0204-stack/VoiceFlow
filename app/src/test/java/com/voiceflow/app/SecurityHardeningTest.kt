package com.voiceflow.app

import com.voiceflow.app.provider.EndpointSecurityPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SecurityHardeningTest {

    @Test
    fun `validateBaseUrl allows https and loopback only, rejecting remote http and credentials`() {
        assertTrue(
            EndpointSecurityPolicy.validateBaseUrl("https://generativelanguage.googleapis.com").isSuccess
        )
        assertTrue(
            EndpointSecurityPolicy.validateBaseUrl("http://localhost:8080").isSuccess
        )
        assertTrue(
            EndpointSecurityPolicy.validateBaseUrl("http://127.0.0.1:9000/v1").isSuccess
        )

        assertTrue(
            EndpointSecurityPolicy.validateBaseUrl("http://example.com/v1").isFailure
        )
        assertTrue(
            EndpointSecurityPolicy.validateBaseUrl("https://user:pass@example.com/v1").isFailure
        )
        assertTrue(
            EndpointSecurityPolicy.validateBaseUrl("file:///etc/passwd").isFailure
        )
        assertTrue(
            EndpointSecurityPolicy.validateBaseUrl("").isFailure
        )
    }

    @Test
    fun `sanitizeErrorMessage redacts echoed API keys and bearer tokens`() {
        val fakeKey = "sk-test-secret-123456"
        val raw = "Auth failed for key $fakeKey with header Bearer tok_abcdef123456 and AIzaSyDummyKeyValue999"
        val sanitized = EndpointSecurityPolicy.sanitizeErrorMessage(raw, fakeKey)

        assertFalse("Raw key must be redacted", sanitized.contains(fakeKey))
        assertFalse("Bearer token must be redacted", sanitized.contains("tok_abcdef123456"))
        assertFalse("Gemini key pattern must be redacted", sanitized.contains("AIzaSyDummyKeyValue999"))
        assertEquals(
            "Auth failed for key [REDACTED] with header Bearer [REDACTED] and [REDACTED_KEY]",
            sanitized
        )
    }
}
