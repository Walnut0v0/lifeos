package io.lifeos.focuslab

import org.junit.Assert.*
import org.junit.Test

class SystemAppAdmissionPolicyTest {
    @Test fun onlyVerifiedOrdinaryLaunchableSystemAppsCanBeSelected() {
        assertTrue(SystemAppAdmissionPolicy.mayManage(true, true, false))
        assertFalse(SystemAppAdmissionPolicy.mayManage(false, true, false))
        assertFalse(SystemAppAdmissionPolicy.mayManage(true, false, false))
        assertFalse(SystemAppAdmissionPolicy.mayManage(true, true, true))
    }
    @Test fun independentLabDoesNotInheritFormalSystemExceptions() {
        assertTrue(SystemAppAdmissionPolicy.keepsProtected(true, true, false, false))
        assertTrue(SystemAppAdmissionPolicy.keepsProtected(true, false, true, false))
        assertTrue(SystemAppAdmissionPolicy.keepsProtected(true, true, true, true))
        assertFalse(SystemAppAdmissionPolicy.keepsProtected(true, true, true, false))
        assertFalse(SystemAppAdmissionPolicy.keepsProtected(false, false, false, false))
    }
    @Test fun protectionStillOverridesWhitelistAndCategoryRules() {
        assertTrue(CategoryAccessPolicy.allows(true, false, false))
        assertFalse(CategoryAccessPolicy.allows(false, false, true))
        assertTrue(CategoryAccessPolicy.allows(false, true, false))
        assertTrue(WhitelistPolicy.blocks(true, true, false, false, true))
        assertFalse(WhitelistPolicy.blocks(true, true, false, true, true))
    }
}
