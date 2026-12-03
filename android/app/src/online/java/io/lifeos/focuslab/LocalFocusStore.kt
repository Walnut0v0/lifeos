package io.lifeos.focuslab

import android.content.Context
import android.util.AtomicFile
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

/** One private local document; never sent to the schedule publisher or written into PlanStore. */
class LocalFocusStore(context: Context) {
    private val app = context.applicationContext
    private val file = AtomicFile(File(app.filesDir, "local-focus-v1.json"))
    companion object {
        private val lock = Any()
        private var cachedPath = ""
        private var cachedStamp = -1L
        private var cachedRows = emptyList<LocalFocusBlock>()
    }
    fun load(): List<LocalFocusBlock> = synchronized(lock) {
        val backup = File(file.baseFile.path + ".bak")
        if (!file.baseFile.exists() && !backup.exists()) return@synchronized emptyList()
        val stamp = file.baseFile.lastModified()
        if (cachedPath == file.baseFile.path && cachedStamp == stamp && !backup.exists()) return@synchronized cachedRows
        val raw = file.openRead().use { require(it.channel.size() <= 128000); it.readBytes().toString(Charsets.UTF_8) }
        require(raw.length <= 32000)
        val array = JSONArray(raw)
        require(array.length() <= 64)
        val rows = (0 until array.length()).map { index -> array.getJSONObject(index).let {
            LocalFocusBlock(it.getString("id"), it.getString("title"), it.getLong("start"), it.getLong("end"))
        } }.also(LocalFocusPolicy::validateRows)
        cachedPath = file.baseFile.path; cachedStamp = file.baseFile.lastModified(); cachedRows = rows
        rows
    }
    fun change(id: String, replacement: LocalFocusBlock?) = synchronized(lock) {
        PlanStore(app).withCurrent { raw ->
            val now = System.currentTimeMillis()
            val zone = ZoneId.of(raw?.timezone ?: FocusExchangeV1.REPORT_ZONE)
            val dayStart = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
            val rows = load().filter { it.end > dayStart }
            val cloud = EffectiveSchedule.apply(raw, FocusBudget(app)::extension)
            val effective = PlanRuntime.effectivePlan(app)
            val active = LabStore(app).phase() == Phase.ACTIVE || ScheduleEngine.resolve(effective, now).task != null ||
                SleepRuntime.decision(app, effective, now).mode in setOf(SleepMode.NIGHT, SleepMode.MORNING)
            val next = LocalFocusPolicy.validateChange(rows, replacement, id, cloud, now, zone, active)
            val json = JSONArray(next.map { JSONObject().put("id", it.id).put("title", it.title).put("start", it.start).put("end", it.end) }).toString()
            require(json.length <= 32000)
            val output = file.startWrite()
            try { output.write(json.toByteArray(Charsets.UTF_8)); file.finishWrite(output) }
            catch (error: Exception) { file.failWrite(output); throw error }
            cachedPath = file.baseFile.path; cachedStamp = file.baseFile.lastModified(); cachedRows = next
        }
    }
}
