package io.lifeos.focuslab

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.OffsetDateTime

object ScheduleCodec {
    const val MAX_BYTES = 262144
    private fun integer(json: JSONObject, key: String): Long {
        val value = json.get(key)
        require(value is Long || value is Int)
        return (value as Number).toLong()
    }
    private fun string(json: JSONObject, key: String): String = json.get(key).also { require(it is String) } as String
    private fun timestamp(value: String): Long = OffsetDateTime.parse(value).toInstant().toEpochMilli()
    fun decode(raw: String): ScheduleSnapshot {
        require(raw.toByteArray(Charsets.UTF_8).size <= MAX_BYTES)
        val json = JSONObject(raw)
        require(integer(json, "schema_version") == 1L)
        val array = json.getJSONArray("tasks")
        require(array.length() <= 512)
        val sleep=json.optJSONObject("sleep_supervision")
        require(!json.has("sleep_supervision") || sleep!=null)
        if(sleep!=null)require(integer(sleep,"version")==1L)
        fun overrides(key:String):List<SleepOverride> {
            if(sleep==null || !sleep.has(key))return emptyList()
            val values=sleep.getJSONArray(key);require(values.length()<=64)
            return (0 until values.length()).map { i -> values.getJSONObject(i).let { SleepOverride(timestamp(string(it,"start_at")),timestamp(string(it,"end_at"))) } }
        }
        return ScheduleSnapshot(integer(json, "revision"), timestamp(string(json, "generated_at")), string(json, "timezone"), timestamp(string(json, "valid_until")),
            (0 until array.length()).map { i -> array.getJSONObject(i).let {
                PlannedTask(string(it, "task_id"), if (it.has("title")) string(it, "title") else "", timestamp(string(it, "start_at")), timestamp(string(it, "end_at")), string(it, "focus_mode"),
                    if (it.has("focus_policy")) TaskFocusPolicy.decode(it.getJSONObject("focus_policy")) else null)
            } }.sortedBy { it.start },SleepCalendar(overrides("holidays"),overrides("overnight_exemptions"))).also { ScheduleEngine.validate(it) }
    }
    fun encode(plan: ScheduleSnapshot): String = JSONObject().put("schema_version", 1).put("revision", plan.revision)
        .put("generated_at", Instant.ofEpochMilli(plan.generatedAt).toString()).put("timezone", plan.timezone)
        .put("valid_until", Instant.ofEpochMilli(plan.validUntil).toString()).put("tasks", JSONArray(plan.tasks.map {
            JSONObject().put("task_id", it.id).put("title", it.title).put("start_at", Instant.ofEpochMilli(it.start).toString())
                .put("end_at", Instant.ofEpochMilli(it.end).toString()).put("focus_mode", it.mode)
                .apply { it.focusPolicy?.let { policy -> put("focus_policy", policy.encode()) } }
        })).apply {
            if(plan.sleepCalendar!=SleepCalendar()) {
                fun values(rows:List<SleepOverride>)=JSONArray(rows.map { JSONObject().put("start_at",Instant.ofEpochMilli(it.start).toString()).put("end_at",Instant.ofEpochMilli(it.end).toString()) })
                put("sleep_supervision",JSONObject().put("version",1).put("holidays",values(plan.sleepCalendar.holidays)).put("overnight_exemptions",values(plan.sleepCalendar.overnight)))
            }
        }.toString()
}
