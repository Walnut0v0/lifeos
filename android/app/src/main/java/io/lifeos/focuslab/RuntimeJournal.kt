package io.lifeos.focuslab

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Bounded fixed-code execution history, separate from the short window-event ring. No app names/content. */
object RuntimeJournal {
    private val executor = Executors.newSingleThreadScheduledExecutor()
    @Volatile private var initialized = false
    @Volatile private var snapshot = "[]"
    private var entries = mutableListOf<JSONObject>()
    private var file: AtomicFile? = null
    private var dirty = false
    private var flushScheduled = false
    @Synchronized fun initialize(context: Context) {
        if (initialized) return
        initialized = true
        val app = context.applicationContext
        executor.execute {
            file = AtomicFile(File(app.filesDir, "runtime-health-v1.json"))
            try {
                val saved = file!!.openRead().use { JSONArray(it.readBytes().toString(Charsets.UTF_8)) }
                for (index in 0 until saved.length()) {
                    val item = saved.getJSONObject(index)
                    if (ExecutionContinuityPolicy.journalCode(item.optString("code"))) entries.add(JSONObject()
                        .put("at", item.getLong("at")).put("code", item.getString("code"))
                        .apply { if (item.has("duration_ms")) put("duration_ms", item.getLong("duration_ms").coerceAtLeast(0)) })
                }
                prune(); publish()
            } catch (_: Exception) { entries.clear() }
        }
    }
    fun record(context: Context, code: String, durationMs: Long? = null) {
        if (!ExecutionContinuityPolicy.journalCode(code)) return
        initialize(context)
        val at = System.currentTimeMillis()
        executor.execute {
            entries.add(JSONObject().put("at", at).put("code", code).apply { durationMs?.let { put("duration_ms", it.coerceAtLeast(0)) } })
            prune(); publish(); dirty = true
            if (!flushScheduled) { flushScheduled = true; executor.schedule({ flushScheduled = false; flush() }, 5, TimeUnit.SECONDS) }
        }
    }
    private fun prune() {
        val oldest = System.currentTimeMillis() - ExecutionContinuityPolicy.JOURNAL_RETENTION
        entries = entries.filter { it.optLong("at") >= oldest }.takeLast(ExecutionContinuityPolicy.JOURNAL_LIMIT).toMutableList()
    }
    private fun publish() { snapshot = JSONArray(entries).toString() }
    private fun flush() {
        if (!dirty) return
        var stream: java.io.FileOutputStream? = null
        try {
            stream = file?.startWrite() ?: return
            stream.write(snapshot.toByteArray(Charsets.UTF_8)); file?.finishWrite(stream); dirty = false
        } catch (_: Exception) { if (stream != null) file?.failWrite(stream) }
    }
    fun snapshot(context: Context): String { initialize(context); return snapshot }
    fun clear(context: Context) {
        initialize(context)
        executor.execute { entries.clear(); publish(); dirty = true; flush() }
    }
}
