package io.lifeos.focuslab

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.security.MessageDigest

/** Reads only source, key hash, timestamps, flags and public category. Never notification content. */
class SleepNotificationListener:NotificationListenerService() {
    override fun onListenerConnected() { SleepRuntime.listener(this,true) }
    override fun onListenerDisconnected() { SleepRuntime.listener(this,false) }
    override fun onDestroy() { SleepRuntime.listener(this,false);super.onDestroy() }
    override fun onNotificationPosted(sbn:StatusBarNotification?) {
        if(sbn==null)return
        if(sbn.user!=android.os.Process.myUserHandle())return
        val app=when(sbn.packageName) { SleepRuntime.WECHAT -> SleepChatApp.WECHAT;SleepRuntime.QQ -> SleepChatApp.QQ;else -> return }
        val notification=sbn.notification ?: return
        val identity=MessageDigest.getInstance("SHA-256").digest(sbn.key.toByteArray()).joinToString("") { "%02x".format(it) }
        SleepRuntime.posted(this,SleepNotificationMetadata(app,identity,notification.`when`,sbn.postTime,
            notification.category==Notification.CATEGORY_MESSAGE,notification.flags and Notification.FLAG_GROUP_SUMMARY!=0,notification.flags and Notification.FLAG_ONGOING_EVENT!=0))
    }
}
