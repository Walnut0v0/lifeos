package io.lifeos.focuslab

import org.json.JSONArray

/** Stable rows for the phone-owned tab. Writes only this installation's changed rows. */
object AppCatalogExchange {
    data class Entry(val packageName: String, val label: String, val category: String, val source: String)
    data class Update(val row: Int, val values: List<Any>)

    fun updates(alias: String, existing: JSONArray, installed: List<Entry>, now: String): List<Update> {
        require(existing.length() < 20000 && installed.size <= 1000)
        require(installed.map { it.packageName }.distinct().size == installed.size)
        val rows = mutableMapOf<String, Pair<Int, JSONArray>>()
        var last = 1
        for (i in 0 until existing.length()) {
            val row = existing.getJSONArray(i)
            if ((0..6).any { row.optString(it).isNotEmpty() }) last = i + 2
            if (row.optString(0) != alias) continue
            val pkg = row.optString(1)
            require(pkg.isNotBlank() && rows.put(pkg, (i + 2) to row) == null) { "DUPLICATE_ROW_KEY" }
        }
        val changes = mutableListOf<Update>()
        for (app in installed.sortedBy { it.packageName }) {
            val prior = rows.remove(app.packageName)
            val values = listOf(alias, app.packageName, app.label, app.category, app.source, true)
            if (prior == null || !FocusExchangeV1.sameRow(values, prior.second)) {
                changes.add(Update(prior?.first ?: ++last, values + now))
            }
        }
        for ((position, row) in rows.values) {
            if (row.opt(5) != false) {
                changes.add(Update(position, listOf(alias, row.getString(1), row.optString(2),
                    row.optString(3), row.optString(4), false, now)))
            }
        }
        require(last <= 20000)
        return changes.sortedBy { it.row }
    }
}
