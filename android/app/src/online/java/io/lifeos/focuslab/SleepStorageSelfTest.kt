package io.lifeos.focuslab

import android.content.Context
import android.content.ContextWrapper
import android.util.AtomicFile
import java.io.File
import java.util.UUID

/** Reachable externally only through the debug DUMP-protected receiver. Never touches real quotas. */
object SleepStorageSelfTest {
    fun run(context:Context):String {
        val directory=File(context.cacheDir,"sleep-test-"+UUID.randomUUID()).apply { mkdirs() }
        val isolated=object:ContextWrapper(context) {
            override fun getApplicationContext():Context=this
            override fun getFilesDir():File=directory
        }
        return try {
            val ledger=SleepLedgerStore(isolated);check(ledger.read()==null)
            val first=SleepBudget.request(SleepBudgetState(123),SleepGrantKind.INSOMNIA,"fake-receipt",60000,1000,1)
            ledger.write(first);check(ledger.read()==first)
            val closed=SleepBudget.close(ledger.read()!!,31000,1);ledger.write(closed)
            check(ledger.read()!!.insomniaUsed==30000L)
            check(SleepBudget.request(ledger.read()!!,SleepGrantKind.INSOMNIA,"fake-receipt",60000,40000,1)==closed)
            "ISOLATED_SLEEP_LEDGER_PASSED"
        } catch (_:Exception) { "ISOLATED_SLEEP_LEDGER_FAILED" }
        finally { AtomicFile(File(directory,"sleep-budget-v1.json")).delete();directory.delete() }
    }
}
