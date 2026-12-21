package com.voiceflow.app

import com.voiceflow.app.data.ApiProviderProfile
import com.voiceflow.app.data.ApiProviderType
import com.voiceflow.app.data.TranscriptionMode
import com.voiceflow.app.live.OpenAiRealtimeTranscribeEngine
import com.voiceflow.app.live.TranscriptionEngineListener
import com.voiceflow.app.live.TranscriptionRequestConfig
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class OpenAiRealtimeTranscribeEngineTest {

    @Test
    fun `matches committed item_id on finalize and treats empty commit while finishing as clean completion`() = runBlocking {
        val server = MockWebServer()
        val readyLatch = CountDownLatch(1)
        val errors = Collections.synchronizedList(mutableListOf<String>())

        server.enqueue(
            MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val json = JSONObject(text)
                    when (json.optString("type")) {
                        "input_audio_buffer.commit" -> {
                            // Server commits final turn as item_2, while earlier turn item_1 completes first
                            webSocket.send("""{"type":"input_audio_buffer.committed","item_id":"item_2"}""")
                            webSocket.send("""{"type":"conversation.item.input_audio_transcription.completed","item_id":"item_1","transcript":"First part."}""")
                            webSocket.send("""{"type":"conversation.item.input_audio_transcription.completed","item_id":"item_2","transcript":"Second part."}""")
                        }
                    }
                }
            })
        )
        server.start()

        val client = OkHttpClient()
        try {
            val profile = ApiProviderProfile(
                id = "openai_test",
                name = "OpenAI",
                type = ApiProviderType.OPENAI_COMPATIBLE,
                baseUrl = server.url("").toString().trimEnd('/')
            )
            val engine = OpenAiRealtimeTranscribeEngine(
                client = client,
                config = TranscriptionRequestConfig(
                    provider = profile,
                    apiKey = "sk-test",
                    modelId = "gpt-4o-transcribe",
                    discoveredModel = null,
                    mode = TranscriptionMode.SMART,
                    customVocabulary = emptyList(),
                    languageCodes = emptyList()
                )
            )
            engine.start(object : TranscriptionEngineListener {
                override fun onReady() {
                    readyLatch.countDown()
                }
                override fun onInterimTranscript(text: String) = Unit
                override fun onFinalTranscriptUpdated(text: String) = Unit
                override fun onError(message: String) {
                    errors.add(message)
                }
            })
            assertTrue(readyLatch.await(5, TimeUnit.SECONDS))

            val finalTranscript = engine.finishAndAwaitFinal(timeoutMs = 3000L)
            assertEquals("First part. Second part.", finalTranscript)
            assertTrue("Expected zero errors, got $errors", errors.isEmpty())
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
            server.shutdown()
        }
    }

    @Test
    fun `treats input_audio_buffer_commit_empty during finish as clean completion without error`() = runBlocking {
        val server = MockWebServer()
        val readyLatch = CountDownLatch(1)
        val errors = Collections.synchronizedList(mutableListOf<String>())

        server.enqueue(
            MockResponse().withWebSocketUpgrade(object : WebSocketListener() {
                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    val json = JSONObject(text)
                    when (json.optString("type")) {
                        "transcription_session.update" -> {
                            webSocket.send("""{"type":"conversation.item.input_audio_transcription.completed","item_id":"item_1","transcript":"Already committed by VAD."}""")
                        }
                        "input_audio_buffer.commit" -> {
                            webSocket.send("""{"type":"error","error":{"code":"input_audio_buffer_commit_empty","message":"Error committing input audio buffer: buffer too small."}}""")
                        }
                    }
                }
            })
        )
        server.start()

        val client = OkHttpClient()
        try {
            val profile = ApiProviderProfile(
                id = "openai_test",
                name = "OpenAI",
                type = ApiProviderType.OPENAI_COMPATIBLE,
                baseUrl = server.url("").toString().trimEnd('/')
            )
            val engine = OpenAiRealtimeTranscribeEngine(
                client = client,
                config = TranscriptionRequestConfig(
                    provider = profile,
                    apiKey = "sk-test",
                    modelId = "gpt-4o-transcribe",
                    discoveredModel = null,
                    mode = TranscriptionMode.SMART,
                    customVocabulary = emptyList(),
                    languageCodes = emptyList()
                )
            )
            engine.start(object : TranscriptionEngineListener {
                override fun onReady() {
                    readyLatch.countDown()
                }
                override fun onInterimTranscript(text: String) = Unit
                override fun onFinalTranscriptUpdated(text: String) = Unit
                override fun onError(message: String) {
                    errors.add(message)
                }
            })
            assertTrue(readyLatch.await(5, TimeUnit.SECONDS))
            Thread.sleep(150)

            val finalTranscript = engine.finishAndAwaitFinal(timeoutMs = 3000L)
            assertEquals("Already committed by VAD.", finalTranscript)
            assertTrue("Expected zero errors on commit_empty, got $errors", errors.isEmpty())
        } finally {
            client.dispatcher.executorService.shutdown()
            client.connectionPool.evictAll()
            server.shutdown()
        }
    }
}
