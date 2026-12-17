package io.lifeos.focuslab

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TaskFocusPolicyTest {
    @Test fun taskPackageRulesTakePriorityOverCategoriesAndPreserveDefaultElsewhere() {
        val base = setOf("demo.reader", "demo.browser", "demo.notes")
        val managed = base + setOf("demo.calc", "demo.edge")
        val categories = mapOf("demo.calc" to AppCategory.STUDY, "demo.edge" to AppCategory.SYSTEM, "demo.notes" to AppCategory.PRODUCTIVITY)
        val policy = TaskFocusPolicy(setOf("demo.edge", "demo.missing"), setOf("demo.browser"),
            setOf("education"), setOf("system", "productivity"), 25)
        assertEquals(setOf("demo.reader", "demo.calc", "demo.edge"), policy.whitelist(base, managed, categories))
        assertEquals(base, TaskFocusPolicy().whitelist(base, managed, categories))
    }

    @Test fun roundTripAndRevisionChecksIncludePolicyAndBudget() {
        val start = 1_800_000_000_000L
        val task = PlannedTask("demo", "", start, start + 60_000, "focus",
            TaskFocusPolicy(allowPackages = setOf("demo.edge"), pauseSeconds = 600))
        val schedule = ScheduleSnapshot(1, start, "Asia/Singapore", start + 120_000, listOf(task))
        assertEquals(schedule, ScheduleCodec.decode(ScheduleCodec.encode(schedule)))
        val changed = schedule.copy(tasks = listOf(task.copy(focusPolicy = TaskFocusPolicy(pauseSeconds = 25))))
        assertFalse(ScheduleEngine.accepts(schedule, changed))
        assertTrue(ScheduleEngine.accepts(schedule, changed.copy(revision = 2)))
    }

    @Test fun rejectsAmbiguousPoliciesAndInvalidLimits() {
        assertEquals(180, TaskFocusPolicy.decode(JSONObject()).pauseSeconds)
        assertEquals(0, TaskFocusPolicy.decode(JSONObject("""{"pause_seconds":0}""")).pauseSeconds)
        assertEquals(600, TaskFocusPolicy.decode(JSONObject("""{"pause_seconds":600}""")).pauseSeconds)
        listOf(
            """{"pause_seconds":-1}""", """{"pause_seconds":601}""", """{"pause_seconds":"9"}""",
            """{"allow_packages":["demo.edge"],"deny_packages":["demo.edge"]}""",
            """{"allow_categories":["nonexistent"]}"""
        ).forEach { raw -> assertTrue(runCatching { TaskFocusPolicy.decode(JSONObject(raw)) }.isFailure) }
        assertNull(PauseState().reserve(10000, 10000, 1, 0))
        val used = PauseState().reserve(30000, 10000, 1, 20000)!!
        assertEquals(20000L, used.reserved)
        assertNull(used.reserve(5000, 31000, 1, 20000))
    }

    @Test fun catalogRerunUsesStableKeysAndLeavesOtherInstallationsAlone() {
        val item = AppCatalogExchange.Entry("demo.scope", "=仪器", "research", "manual")
        val old = JSONArray(listOf(
            listOf("unrelated", "demo.other", "Other", "unknown", "unknown", true, "old"),
            listOf("device", "demo.removed", "Old", "unknown", "unknown", true, "old")
        ))
        val updates = AppCatalogExchange.updates("device", old, listOf(item), "new")
        assertEquals(listOf(3, 4), updates.map { it.row })
        assertEquals(false, updates[0].values[5])
        assertEquals("=仪器", updates[1].values[2])
        val verified = JSONArray(listOf(old.getJSONArray(0), JSONArray(updates[0].values), JSONArray(updates[1].values)))
        assertTrue(AppCatalogExchange.updates("device", verified, listOf(item), "later").isEmpty())
    }
}
