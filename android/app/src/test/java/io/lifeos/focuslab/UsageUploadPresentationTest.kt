package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class UsageUploadPresentationTest {
    @Test fun googleSummarySuccessDoesNotClaimDetailedUpload() {
        val status = UsageUploadPresentation.status(2, 0, true, true)
        assertTrue(status.contains("日汇总已上传"))
        assertTrue(status.contains("详细时段仅在本机"))
        assertTrue(status.contains("尚未接通"))
    }
    @Test fun absentDataIsNotReportedAsSuccessfulUpload() {
        assertEquals("尚无可上传的日汇总", UsageUploadPresentation.status(0, 0, true, true))
    }
    @Test fun onlyCompletedDetailedTransfersGetDetailedSuccess() {
        assertEquals("日汇总及已授权详细时段已上传", UsageUploadPresentation.status(2, 3, true, false))
        assertTrue(UsageUploadPresentation.status(2, 0, true, false).contains("未上传"))
        assertTrue(UsageUploadPresentation.status(2, 0, false, false).contains("未采集或上传"))
    }
}
