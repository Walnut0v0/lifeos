package io.lifeos.focuslab

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class SleepNight(val date: LocalDate, val start: Long, val end: Long)
data class SleepOverride(val start: Long, val end: Long) {
    init { require(end>start) }
    fun contains(now:Long)=now>=start && now<end
}
enum class SleepMode { HOLIDAY, OVERNIGHT_EXEMPT, PLANNED_FOCUS, NIGHT, MORNING, FREE }
data class SleepDecision(val mode:SleepMode,val end:Long?=null,val night:SleepNight?=null)

/** Absolute windows; midnight belongs to the preceding evening's budget. No Android side effects. */
object SleepPolicy {
    fun night(date:LocalDate,zone:ZoneId):SleepNight {
        val early=date.dayOfWeek in setOf(DayOfWeek.MONDAY,DayOfWeek.WEDNESDAY)
        val start=if(early)date.atTime(23,15).atZone(zone) else date.plusDays(1).atStartOfDay(zone)
        return SleepNight(date,start.toInstant().toEpochMilli(),date.plusDays(1).atTime(6,0).atZone(zone).toInstant().toEpochMilli())
    }
    fun resolve(now:Long,zone:ZoneId,focus:List<SleepOverride> = emptyList(),holidays:List<SleepOverride> = emptyList(),
        overnight:List<SleepOverride> = emptyList()):SleepDecision {
        holidays.firstOrNull { it.contains(now) }?.let { return SleepDecision(SleepMode.HOLIDAY,it.end) }
        overnight.firstOrNull { it.contains(now) }?.let { return SleepDecision(SleepMode.OVERNIGHT_EXEMPT,it.end) }
        focus.firstOrNull { it.contains(now) }?.let { return SleepDecision(SleepMode.PLANNED_FOCUS,it.end) }
        val today=Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        listOf(today.minusDays(1),today).map { night(it,zone) }.firstOrNull { now>=it.start && now<it.end }
            ?.let { return SleepDecision(SleepMode.NIGHT,it.end,it) }
        val morning=today.atTime(LocalTime.of(6,0)).atZone(zone).toInstant().toEpochMilli()
        val noon=today.atTime(12,0).atZone(zone).toInstant().toEpochMilli()
        val tomorrow=today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val first=focus.filter { it.start>=morning && it.start<tomorrow }.minOfOrNull { it.start }
        val end=first ?: noon
        return if(now>=morning && now<end)SleepDecision(SleepMode.MORNING,end) else SleepDecision(SleepMode.FREE)
    }
    fun sleepExempt(ordinaryWhitelist:Boolean,chatGpt:Boolean,doubaoOrDeepSeek:Boolean)=chatGpt || (ordinaryWhitelist && !doubaoOrDeepSeek)
    fun morningExempt(ordinaryWhitelist:Boolean,wechatOrQq:Boolean)=ordinaryWhitelist || wechatOrQq
}
