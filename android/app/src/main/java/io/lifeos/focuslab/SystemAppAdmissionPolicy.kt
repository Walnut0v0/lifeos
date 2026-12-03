package io.lifeos.focuslab

object SystemAppAdmissionPolicy {
    fun keepsProtected(system: Boolean, selected: Boolean, formalScope: Boolean, critical: Boolean) = critical || (system && (!selected || !formalScope))
    fun mayManage(system: Boolean, launchable: Boolean, critical: Boolean) = system && launchable && !critical
}
