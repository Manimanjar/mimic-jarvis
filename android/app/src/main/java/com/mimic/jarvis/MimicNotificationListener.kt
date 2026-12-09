package com.mimic.jarvis

import android.app.Notification
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.RemoteInput

class MimicNotificationListener : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        val pkg = posted.packageName ?: return
        if (pkg !in AppInfo.SUPPORTED) return
        val notification: Notification = posted.notification ?: return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val extras: Bundle = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()

        var senderFromStyle: String? = null
        var textFromStyle: String? = null
        val messages = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
        } else {
            @Suppress("DEPRECATION")
            extras.getParcelableArray(Notification.EXTRA_MESSAGES)
        }
        if (messages != null) {
            for (item in messages) {
                val bundle = item as? Bundle ?: continue
                val text = bundle.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
                val sender = when (val rawSender = bundle.get("sender")) {
                    is android.app.Person -> rawSender.name?.toString()?.trim()
                    is CharSequence -> rawSender.toString().trim()
                    else -> null
                }
                if (!text.isNullOrBlank()) {
                    textFromStyle = text
                    if (!sender.isNullOrBlank()) senderFromStyle = sender
                }
            }
        }

        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val plainText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        var text = textFromStyle ?: bigText ?: plainText ?: ""
        var contact = senderFromStyle ?: title

        // Snapchat usually hides the message body: "Kiara sent you a chat".
        if (pkg == AppInfo.SNAPCHAT && text.matches(Regex("(?i).*sent you a (chat|snap).*", RegexOption.DOT_MATCHES_ALL))) {
            val who = text.substringBefore(" sent", text).trim()
            if (who.isNotBlank() && who.length < 40) contact = who
            text = "[Snapchat chat] open Snapchat to read it"
        }
        if (contact.isBlank()) contact = "Unknown"
        if (text.isBlank()) return

        var remoteKey: String? = null
        var replyIntent: android.app.PendingIntent? = null
        val actions = notification.actions
        if (actions != null) {
            for (action in actions) {
                val inputs = action.remoteInputs ?: continue
                for (input in inputs) {
                    if (input is RemoteInput) {
                        remoteKey = input.resultKey
                        replyIntent = action.actionIntent
                        break
                    }
                }
                if (remoteKey != null) break
            }
        }

        Pipeline.handleIncoming(
            ctx = this,
            pkg = pkg,
            contact = contact,
            incoming = text,
            remoteKey = remoteKey,
            replyIntent = replyIntent,
            contentIntent = notification.contentIntent
        )
    }
}
