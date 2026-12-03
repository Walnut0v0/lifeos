package io.lifeos.focuslab

import org.json.JSONArray
import org.json.JSONObject

object SleepBudgetCodec {
    fun encode(state:SleepBudgetState):String=JSONObject().put("version",1).put("night_start",state.nightStart)
        .put("ordinary",state.ordinaryUsed).put("insomnia",state.insomniaUsed).put("messages",state.messageUsed)
        .put("reminded",state.reminded).put("unknown",state.unknownMillis).put("receipts",JSONArray(state.retiredReceipts.sorted()))
        .put("grant",state.grant?.let { JSONObject().put("kind",it.kind.name).put("receipt",it.receipt).put("reserved",it.reserved).put("elapsed",it.elapsedStart).put("boot",it.boot).put("chat",it.chatApp?.name ?: JSONObject.NULL) } ?: JSONObject.NULL).toString()
    fun decode(raw:String):SleepBudgetState {
        require(raw.toByteArray().size<=512000)
        val value=JSONObject(raw);require(value.getInt("version")==1)
        val receipts=value.getJSONArray("receipts");require(receipts.length()<=4096)
        val grant=value.optJSONObject("grant")?.let { SleepGrant(SleepGrantKind.valueOf(it.getString("kind")),it.getString("receipt"),it.getLong("reserved"),it.getLong("elapsed"),it.getInt("boot"),if(it.isNull("chat"))null else SleepChatApp.valueOf(it.getString("chat"))) }
        grant?.let { require(it.reserved<=if(it.kind==SleepGrantKind.INSOMNIA)60000L else 180000L) }
        return SleepBudgetState(value.getLong("night_start"),value.getLong("ordinary"),value.getLong("insomnia"),value.getLong("messages"),value.getBoolean("reminded"),
            (0 until receipts.length()).map { receipts.getString(it).also { r -> require(r.length in 1..128) } }.toSet(),grant,value.getLong("unknown"))
    }
}
