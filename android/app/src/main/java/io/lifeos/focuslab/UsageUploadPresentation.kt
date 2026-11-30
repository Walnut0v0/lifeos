package io.lifeos.focuslab

object UsageUploadPresentation {
    fun status(summaries: Int, detailChunks: Int, localDetails: Boolean, google: Boolean): String = when {
        summaries == 0 -> "尚无可上传的日汇总"
        detailChunks > 0 -> "日汇总及已授权详细时段已上传"
        localDetails && google -> "日汇总已上传；详细时段仅在本机（Google详细上传尚未接通）"
        localDetails -> "日汇总已上传；详细时段仅在本机，未上传"
        else -> "日汇总已上传；未采集或上传详细时段"
    }
}
