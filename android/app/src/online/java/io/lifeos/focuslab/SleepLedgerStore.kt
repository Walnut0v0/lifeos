package io.lifeos.focuslab

import android.content.Context
import android.util.AtomicFile
import java.io.File

/** IO-thread only. A failed write must not publish a newly granted lease. */
class SleepLedgerStore(context:Context) {
    private val file=AtomicFile(File(context.applicationContext.filesDir,"sleep-budget-v1.json"))
    fun read():SleepBudgetState? {
        if(!file.baseFile.exists() && !File(file.baseFile.path+".bak").exists())return null
        require(file.baseFile.length()<=512000)
        return file.openRead().use { require(it.channel.size()<=512000);SleepBudgetCodec.decode(it.readBytes().toString(Charsets.UTF_8)) }
    }
    fun write(value:SleepBudgetState) {
        val bytes=SleepBudgetCodec.encode(value).toByteArray(Charsets.UTF_8);require(bytes.size<=512000)
        val stream=file.startWrite()
        try { stream.write(bytes);file.finishWrite(stream) } catch(e:Exception) { file.failWrite(stream);throw e }
    }
}
