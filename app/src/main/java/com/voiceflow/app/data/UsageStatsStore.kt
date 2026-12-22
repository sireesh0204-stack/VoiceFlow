package com.voiceflow.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

enum class UsageCallType {
    DICTATION,
    REWRITE
}

enum class UsageTimeFilter(val label: String) {
    TODAY("Today"),
    THIS_MONTH("This Month"),
    ALL_TIME("All Time")
}

data class UsageCallRecord(
    val timestampEpochMs: Long,
    val callType: UsageCallType,
    val modelId: String,
    val inputTokens: Long,
    val outputTokens: Long,
    val audioSeconds: Double,
    val costInr: Double
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ts", timestampEpochMs)
        put("type", callType.name)
        put("model", modelId)
        put("in", inputTokens)
        put("out", outputTokens)
        put("sec", audioSeconds)
        put("inr", costInr)
    }

    companion object {
        fun fromJson(obj: JSONObject): UsageCallRecord? {
            val modelId = obj.optString("model", "").trim()
            if (modelId.isEmpty()) return null
            val type = runCatching {
                UsageCallType.valueOf(obj.optString("type", UsageCallType.DICTATION.name))
            }.getOrDefault(UsageCallType.DICTATION)
            return UsageCallRecord(
                timestampEpochMs = obj.optLong("ts", 0L),
                callType = type,
                modelId = modelId,
                inputTokens = obj.optLong("in", 0L).coerceAtLeast(0L),
                outputTokens = obj.optLong("out", 0L).coerceAtLeast(0L),
                audioSeconds = obj.optDouble("sec", 0.0).coerceAtLeast(0.0),
                costInr = obj.optDouble("inr", 0.0).coerceAtLeast(0.0)
            )
        }
    }
}

data class RupeeMilestone(
    val rupeeIndex: Int,
    val crossedEpochMs: Long,
    val callCount: Int,
    val dictationCount: Int,
    val rewriteCount: Int,
    val audioSeconds: Double,
    val inputTokens: Long,
    val outputTokens: Long,
    val topModelId: String
)

data class CurrentRupeeBucket(
    val rupeeIndex: Int,
    val spendInCurrentRupeeInr: Double,
    val callCount: Int,
    val dictationCount: Int,
    val rewriteCount: Int,
    val audioSeconds: Double,
    val inputTokens: Long,
    val outputTokens: Long
) {
    val progressFraction: Float
        get() = (spendInCurrentRupeeInr / 1.0).toFloat().coerceIn(0f, 1f)
}

data class ModelUsageSummary(
    val modelId: String,
    val callCount: Int,
    val dictationCount: Int,
    val rewriteCount: Int,
    val audioSeconds: Double,
    val inputTokens: Long,
    val outputTokens: Long,
    val totalInr: Double
)

data class FilteredUsageSummary(
    val totalInr: Double,
    val callCount: Int,
    val dictationCount: Int,
    val rewriteCount: Int,
    val audioSeconds: Double,
    val inputTokens: Long,
    val outputTokens: Long,
    val byModel: List<ModelUsageSummary>
)

data class UsageSnapshot(
    val totalInr: Double,
    val currentBucket: CurrentRupeeBucket,
    val milestones: List<RupeeMilestone>,
    val filtered: FilteredUsageSummary
)

/**
 * Pure JVM-testable reducer for aggregating usage calls, ₹1 milestone rollovers,
 * and Today / This Month / All-Time summaries.
 */
object UsageStatsReducer {

    const val MAX_RECORDS = 5000

    fun append(existing: List<UsageCallRecord>, record: UsageCallRecord): List<UsageCallRecord> {
        val next = existing + record
        return if (next.size > MAX_RECORDS) next.takeLast(MAX_RECORDS) else next
    }

    fun computeSnapshot(
        records: List<UsageCallRecord>,
        filter: UsageTimeFilter,
        nowEpochMs: Long = System.currentTimeMillis()
    ): UsageSnapshot {
        val sorted = records.sortedBy { it.timestampEpochMs }
        var totalInr = 0.0
        var bucketSpend = 0.0
        var nextRupeeIndex = 1
        var bCalls = 0
        var bDict = 0
        var bRew = 0
        var bSec = 0.0
        var bIn = 0L
        var bOut = 0L
        val bModels = mutableMapOf<String, Int>()
        val milestones = mutableListOf<RupeeMilestone>()

        for (r in sorted) {
            totalInr += r.costInr
            bucketSpend += r.costInr
            bCalls += 1
            if (r.callType == UsageCallType.DICTATION) bDict += 1 else bRew += 1
            bSec += r.audioSeconds
            bIn += r.inputTokens
            bOut += r.outputTokens
            bModels[r.modelId] = (bModels[r.modelId] ?: 0) + 1

            while (bucketSpend >= 1.0 - 1e-9) {
                val topModel = bModels.maxByOrNull { it.value }?.key ?: r.modelId
                milestones.add(
                    RupeeMilestone(
                        rupeeIndex = nextRupeeIndex,
                        crossedEpochMs = r.timestampEpochMs,
                        callCount = bCalls,
                        dictationCount = bDict,
                        rewriteCount = bRew,
                        audioSeconds = bSec,
                        inputTokens = bIn,
                        outputTokens = bOut,
                        topModelId = topModel
                    )
                )
                nextRupeeIndex += 1
                bucketSpend = (bucketSpend - 1.0).coerceAtLeast(0.0)
                bCalls = 0
                bDict = 0
                bRew = 0
                bSec = 0.0
                bIn = 0L
                bOut = 0L
                bModels.clear()
            }
        }

        val currentBucket = CurrentRupeeBucket(
            rupeeIndex = nextRupeeIndex,
            spendInCurrentRupeeInr = bucketSpend.coerceIn(0.0, 0.999999),
            callCount = bCalls,
            dictationCount = bDict,
            rewriteCount = bRew,
            audioSeconds = bSec,
            inputTokens = bIn,
            outputTokens = bOut
        )

        val cutoffMs = filterCutoffEpochMs(filter, nowEpochMs)
        val filteredRecords = if (cutoffMs <= 0L) sorted else sorted.filter { it.timestampEpochMs >= cutoffMs }

        var fInr = 0.0
        var fDict = 0
        var fRew = 0
        var fSec = 0.0
        var fIn = 0L
        var fOut = 0L
        val modelBuckets = mutableMapOf<String, MutableList<UsageCallRecord>>()
        for (r in filteredRecords) {
            fInr += r.costInr
            if (r.callType == UsageCallType.DICTATION) fDict += 1 else fRew += 1
            fSec += r.audioSeconds
            fIn += r.inputTokens
            fOut += r.outputTokens
            modelBuckets.getOrPut(r.modelId) { mutableListOf() }.add(r)
        }

        val byModel = modelBuckets.map { (modelId, list) ->
            ModelUsageSummary(
                modelId = modelId,
                callCount = list.size,
                dictationCount = list.count { it.callType == UsageCallType.DICTATION },
                rewriteCount = list.count { it.callType == UsageCallType.REWRITE },
                audioSeconds = list.sumOf { it.audioSeconds },
                inputTokens = list.sumOf { it.inputTokens },
                outputTokens = list.sumOf { it.outputTokens },
                totalInr = list.sumOf { it.costInr }
            )
        }.sortedByDescending { it.totalInr }

        return UsageSnapshot(
            totalInr = totalInr,
            currentBucket = currentBucket,
            milestones = milestones.asReversed(),
            filtered = FilteredUsageSummary(
                totalInr = fInr,
                callCount = filteredRecords.size,
                dictationCount = fDict,
                rewriteCount = fRew,
                audioSeconds = fSec,
                inputTokens = fIn,
                outputTokens = fOut,
                byModel = byModel
            )
        )
    }

    private fun filterCutoffEpochMs(filter: UsageTimeFilter, nowEpochMs: Long): Long {
        if (filter == UsageTimeFilter.ALL_TIME) return 0L
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowEpochMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (filter == UsageTimeFilter.THIS_MONTH) {
                set(Calendar.DAY_OF_MONTH, 1)
            }
        }
        return cal.timeInMillis
    }
}

/**
 * Persists encrypted on-device API usage records (AES-256-GCM via Android Keystore).
 * Zero data leaves the device.
 */
class UsageStatsStore(
    context: Context,
    private val keyStore: SecureKeyStore = SecureKeyStore(context)
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val _records = MutableStateFlow(load())
    val records: StateFlow<List<UsageCallRecord>> = _records.asStateFlow()

    @Synchronized
    fun recordCall(
        callType: UsageCallType,
        modelId: String,
        inputTokens: Long,
        outputTokens: Long,
        audioSeconds: Double,
        usdToInrRate: Float,
        timestampEpochMs: Long = System.currentTimeMillis()
    ) {
        val cleanModel = modelId.trim()
        if (cleanModel.isEmpty()) return
        val costInr = ModelPricingCatalog.computeCallCostInr(
            modelId = cleanModel,
            inputTokens = inputTokens,
            outputTokens = outputTokens,
            audioSeconds = audioSeconds,
            usdToInrRate = usdToInrRate,
            isVoiceHint = callType == UsageCallType.DICTATION,
            nowEpochMs = timestampEpochMs
        )
        val rec = UsageCallRecord(
            timestampEpochMs = timestampEpochMs,
            callType = callType,
            modelId = cleanModel,
            inputTokens = inputTokens.coerceAtLeast(0L),
            outputTokens = outputTokens.coerceAtLeast(0L),
            audioSeconds = audioSeconds.coerceAtLeast(0.0),
            costInr = costInr
        )
        val updated = UsageStatsReducer.append(_records.value, rec)
        _records.value = updated
        save(updated)
    }

    @Synchronized
    fun clearAll() {
        _records.value = emptyList()
        prefs.edit().remove(KEY_USAGE_ENC).apply()
    }

    private fun load(): List<UsageCallRecord> {
        val encrypted = prefs.getString(KEY_USAGE_ENC, null) ?: return emptyList()
        val decrypted = keyStore.decryptString(encrypted) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(decrypted)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { UsageCallRecord.fromJson(it)?.let(::add) }
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun save(items: List<UsageCallRecord>) {
        val arr = JSONArray(items.map { it.toJson() })
        val encrypted = keyStore.encryptString(arr.toString()) ?: return
        prefs.edit().putString(KEY_USAGE_ENC, encrypted).apply()
    }

    companion object {
        private const val PREFS_NAME = "voiceflow_usage_stats"
        private const val KEY_USAGE_ENC = "usage_records_enc"
    }
}
