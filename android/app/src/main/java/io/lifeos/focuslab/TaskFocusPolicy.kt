package io.lifeos.focuslab

import org.json.JSONArray
import org.json.JSONObject

/** Changes to the phone's default rules for one ordinary planned task. */
data class TaskFocusPolicy(
    val allowPackages: Set<String> = emptySet(),
    val denyPackages: Set<String> = emptySet(),
    val allowCategories: Set<String> = emptySet(),
    val denyCategories: Set<String> = emptySet(),
    val pauseSeconds: Int = FocusBudgetPolicy.DEFAULT_PAUSE_SECONDS
) {
    init {
        require(pauseSeconds in 0..FocusBudgetPolicy.MAX_TASK_PAUSE_SECONDS && allowPackages.intersect(denyPackages).isEmpty() &&
            allowCategories.intersect(denyCategories).isEmpty())
    }

    fun whitelist(base: Set<String>, managed: Set<String>, categories: Map<String, AppCategory>): Set<String> {
        if (allowCategories.isEmpty() && denyCategories.isEmpty()) {
            return (base + allowPackages.intersect(managed)) - denyPackages
        }
        return (base + managed).filterTo(mutableSetOf()) { pkg ->
            val category = categories[pkg]?.let(FocusExchangeV1::category)
            when {
                pkg in denyPackages -> false
                pkg in allowPackages -> pkg in managed || pkg in base
                category in denyCategories -> false
                category in allowCategories -> pkg in managed || pkg in base
                else -> pkg in base
            }
        }
    }

    fun encode(): JSONObject = JSONObject()
        .put("allow_packages", JSONArray(allowPackages.sorted()))
        .put("deny_packages", JSONArray(denyPackages.sorted()))
        .put("allow_categories", JSONArray(allowCategories.sorted()))
        .put("deny_categories", JSONArray(denyCategories.sorted()))
        .put("pause_seconds", pauseSeconds)

    companion object {
        private val packagePattern = Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+")
        private val categoryIds = AppCategory.entries.map(FocusExchangeV1::category).toSet()
        private val fields = setOf("allow_packages", "deny_packages", "allow_categories", "deny_categories", "pause_seconds")

        fun decode(value: JSONObject): TaskFocusPolicy {
            require(value.keys().asSequence().all { it in fields })
            fun set(key: String, valid: (String) -> Boolean): Set<String> {
                if (!value.has(key)) return emptySet()
                val array = value.getJSONArray(key)
                require(array.length() <= 128)
                return (0 until array.length()).map { i ->
                    (array.get(i) as? String)?.takeIf(valid) ?: error("INVALID_FOCUS_POLICY")
                }.toSet().also { require(it.size == array.length()) }
            }
            val pauseSeconds = if (value.has("pause_seconds")) value.get("pause_seconds") as? Int
                ?: error("INVALID_FOCUS_POLICY") else FocusBudgetPolicy.DEFAULT_PAUSE_SECONDS
            return TaskFocusPolicy(
                set("allow_packages") { it.length <= 160 && packagePattern.matches(it) },
                set("deny_packages") { it.length <= 160 && packagePattern.matches(it) },
                set("allow_categories") { it in categoryIds },
                set("deny_categories") { it in categoryIds },
                pauseSeconds
            )
        }
    }
}
