package com.example.data.whatsapp

import android.app.Notification
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.Executors

/**
 * Lightweight, 100% offline NotificationListenerService.
 * Listens ONLY to com.whatsapp and com.whatsapp.w4b notifications (works even when screen is off or locked).
 */
class WhatsAppNotificationService : NotificationListenerService() {

    private val ioExecutor = Executors.newSingleThreadExecutor()
    private val store by lazy { WhatsAppMessageStore(applicationContext) }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val posted = sbn ?: return
        val pkg = posted.packageName ?: return
        if (!WhatsAppNotificationFilter.isAllowedPackage(pkg)) return

        val notification = posted.notification ?: return
        val extras = notification.extras ?: return

        val isOngoing = (notification.flags and Notification.FLAG_ONGOING_EVENT) != 0
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isCallCategory = notification.category == Notification.CATEGORY_CALL

        val rawTitle = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val convTitle = extras.getCharSequence(Notification.EXTRA_CONVERSATION_TITLE)?.toString()

        val messageBundle = extractLatestMessagingStyleBundle(extras)
        val extractedText = messageBundle?.getCharSequence("text")?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()

        if (WhatsAppNotificationFilter.isSystemOrSummaryNotification(
                title = rawTitle ?: convTitle,
                text = extractedText,
                isOngoing = isOngoing,
                isGroupSummary = isGroupSummary,
                isCallCategory = isCallCategory
            )
        ) {
            return
        }

        val bundleSender = messageBundle?.getCharSequence("sender")?.toString()
            ?.takeIf { it.isNotBlank() }
        val (parsedGroup, parsedSender) = if (bundleSender != null && !convTitle.isNullOrBlank()) {
            convTitle.trim() to bundleSender.trim()
        } else {
            WhatsAppNotificationFilter.parseSenderAndGroup(
                rawTitle = bundleSender ?: rawTitle,
                conversationTitle = convTitle
            )
        }

        val ts = messageBundle?.getLong("time", 0L)?.takeIf { it > 0L }
            ?: posted.postTime.takeIf { it > 0L }
            ?: System.currentTimeMillis()

        val record = WhatsAppMessageRecord(
            packageName = pkg,
            sender = parsedSender,
            chatGroup = parsedGroup,
            text = extractedText.orEmpty().trim(),
            timestampMs = ts
        )

        ioExecutor.execute {
            runCatching { store.insertIfNew(record) }
        }
    }

    @Suppress("DEPRECATION")
    private fun extractLatestMessagingStyleBundle(extras: Bundle): Bundle? {
        return runCatching {
            val parcelables = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                extras.getParcelableArray(Notification.EXTRA_MESSAGES, Bundle::class.java)
            } else {
                extras.getParcelableArray(Notification.EXTRA_MESSAGES)
                    ?.mapNotNull { it as? Bundle }
                    ?.toTypedArray()
            }
            parcelables?.lastOrNull()
        }.getOrNull()
    }

    override fun onDestroy() {
        ioExecutor.shutdownNow()
        super.onDestroy()
    }

    companion object {
        fun isNotificationAccessEnabled(context: Context): Boolean {
            return runCatching {
                NotificationManagerCompat.getEnabledListenerPackages(context)
                    .contains(context.packageName)
            }.getOrDefault(false)
        }
    }
}
