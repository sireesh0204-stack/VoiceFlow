package com.voiceflow.app

import android.app.Application
import com.voiceflow.app.data.ClipboardVaultStore
import com.voiceflow.app.data.DictationHistoryStore
import com.voiceflow.app.data.SecureKeyStore
import com.voiceflow.app.data.UsageStatsStore
import com.voiceflow.app.data.VoiceFlowSettings
import com.voiceflow.app.local.LocalModelManager
import okhttp3.ConnectionSpec
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

class VoiceFlowApp : Application() {

    lateinit var keyStore: SecureKeyStore
        private set

    lateinit var settings: VoiceFlowSettings
        private set

    lateinit var history: DictationHistoryStore
        private set

    lateinit var usageStats: UsageStatsStore
        private set

    lateinit var localModels: LocalModelManager
        private set

    lateinit var clipboardVault: ClipboardVaultStore
        private set

    lateinit var snippets: com.voiceflow.app.data.SnippetsStore
        private set

    lateinit var scratchpad: com.voiceflow.app.data.ScratchpadStore
        private set

    lateinit var httpClient: OkHttpClient
        private set

    override fun onCreate() {
        super.onCreate()
        instance = this
        keyStore = SecureKeyStore(this)
        settings = VoiceFlowSettings(this)
        history = DictationHistoryStore(this, keyStore)
        usageStats = UsageStatsStore(this, keyStore)
        localModels = LocalModelManager(this)
        clipboardVault = ClipboardVaultStore(this, keyStore)
        snippets = com.voiceflow.app.data.SnippetsStore(this, keyStore)
        scratchpad = com.voiceflow.app.data.ScratchpadStore(this, keyStore)
        httpClient = OkHttpClient.Builder()
            .connectionSpecs(listOf(ConnectionSpec.MODERN_TLS))
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .pingInterval(20, TimeUnit.SECONDS)
            .build()
    }

    companion object {
        @Volatile
        lateinit var instance: VoiceFlowApp
            private set
    }
}
