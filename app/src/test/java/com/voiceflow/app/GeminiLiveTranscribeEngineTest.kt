package com.voiceflow.app

import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.live.GeminiLiveTranscribeEngine
import com.voiceflow.app.live.TranscriptionEngineListener
import com.voiceflow.app.live.TranscriptionRequestConfig
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.ByteString.Companion.encodeUtf8
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class GeminiLiveTranscribeEngineTest {

    @Test
    fun `buffers pre-connect audio, sends header auth, parses binary JSON frames, and finalizes`() = runBlocking {
        val server = MockWebServer()
        val receivedByServer = Collections.synchronizedList(mutableListOf<String>())
        val authHeaders = Collections.synchronizedList(mutableListOf<String>())
        val readyLatch = CountDownLatch(1)

        server.enqueue(
            MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    // Handshake complete; wait for setup message
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    receivedByServer.add(text)
                    val json = JSONObject(text)
                    when {
                        json.has("setup") -> {
                            // Reply with setupComplete as binary UTF-8 frame (mirrors real Gemini Live)
                            webSocket.send("""{"setupComplete":{}}""".encodeUtf8())
                        }
                        json.optJSONObject("realtimeInput")?.has("audio") == true -> {
                            webSocket.send("""{"serverContent":{"interimInputTranscription":{"text":"um testing one two"}}}""")
                        }
                        json.optJSONObject("realtimeInput")?.optBoolean("audioStreamEnd") == true -> {
                            webSocket.send(
                                """{"serverContent":{"inputTranscription":{"text":"Testing one, two."},"turnComplete":true}}""".encodeUtf8()
                            )
                        }
                    }
                }
            })
        )
        server.start()

        try {
            val baseUrl = server.url("").toString().trimEnd('/')
            val client = OkHttpClient.Builder()
                .addInterceptor { chain ->
                    chain.request().header("x-goog-api-key")?.let { authHeaders.add(it) }
                    chain.proceed(chain.request())
                }
                .build()

            val profile = ApiProviderProfile(
                id = "test_gemini",
                name = "Test Gemini",
                type = ApiProviderType.GEMINI,
                baseUrl = baseUrl
            )
            val engine = GeminiLiveTranscribeEngine(
                client = client,
                config = TranscriptionRequestConfig(
                    provider = profile,
                    apiKey = "AIzaTestKey123",
                    modelId = "gemini-transcribe-live-1",
                    discoveredModel = null,
                    mode = TranscriptionMode.SMART,
                    customVocabulary = listOf("VoiceFlow"),
                    languageCodes = emptyList()
                )
            )

            val interimSeen = Collections.synchronizedList(mutableListOf<String>())
            engine.start(object : TranscriptionEngineListener {
                override fun onReady() {
                    readyLatch.countDown()
                }
                override fun onInterimTranscript(text: String) {
                    interimSeen.add(text)
                }
                override fun onFinalTranscriptUpdated(text: String) = Unit
                override fun onError(message: String) = Unit
            })

            // Send PCM chunk BEFORE setupComplete arrives -> must be buffered and flushed!
            engine.sendAudioPcm16k(ByteArray(320) { 1 }, 320)
            assertTrue("Expected setupComplete", readyLatch.await(5, TimeUnit.SECONDS))

            val finalTranscript = engine.finishAndAwaitFinal(timeoutMs = 3000L)
            assertEquals("Testing one, two.", finalTranscript)
            assertEquals("AIzaTestKey123", authHeaders.firstOrNull())
            assertTrue("Expected buffered audio to be sent", receivedByServer.any { it.contains("\"audio\"") })
            assertTrue("Expected audioStreamEnd", receivedByServer.any { it.contains("\"audioStreamEnd\":true") })
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
        } finally {
            server.shutdown()
        }
    }
}
