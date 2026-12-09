package com.payamyar.smsforwarder.sms

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import com.payamyar.smsforwarder.data.RuleStorage
import com.payamyar.smsforwarder.model.DeliveryLog
import com.payamyar.smsforwarder.model.ForwardingRule
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class SmsDeliverReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val isDefaultSmsApp = Telephony.Sms.getDefaultSmsPackage(context) == context.packageName

        // جلوگیری از پردازش تکراری وقتی اپ به عنوان Default SMS App فعال است
        if (action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION && isDefaultSmsApp) return
        if (action != Telephony.Sms.Intents.SMS_DELIVER_ACTION &&
            action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION
        ) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val sender = messages.first().originatingAddress.orEmpty()
        val fullBody = messages.joinToString(separator = "") { it.messageBody.orEmpty() }
        val timestamp = messages.first().timestampMillis

        // تشخیص دقیق اسلات سیم‌کارت (سیم‌کارت ۱ یا سیم‌کارت ۲)
        val subId = extractSubscriptionId(intent)
        val (simSlotNumber, operatorName) = resolveSimSlot(context, subId)
        val simKey = if (simSlotNumber == 2) "sim2" else "sim1"

        val storage = RuleStorage(context)
        val templates = storage.getTemplates()
        val matchedRules = storage.getRules().filter { rule ->
            matchesRule(rule, simKey, sender, fullBody)
        }

        val immediateSilentDelete = matchedRules.any { it.autoDelete && !it.deleteOnlyOnSuccess }
        val deleteAfterSuccess = matchedRules.any { it.autoDelete && it.deleteOnlyOnSuccess }

        // اگر برنامه Default SMS است:
        // ۱) اگر حذف فوری بی‌قیدوشرط فعال باشد، اصلاً در صندوق گوشی ذخیره نمی‌شود (حذف آنی کامل).
        // ۲) در غیر این صورت ذخیره می‌شود و آیدی ردیف برای حذف بعد از موفقیت نگه داشته می‌شود.
        var insertedRowId = -1L
        if (isDefaultSmsApp && !immediateSilentDelete) {
            insertedRowId = insertToSystemInbox(context, sender, fullBody, timestamp, subId)
        }

        if (matchedRules.isEmpty()) return

        for (rule in matchedRules) {
            val templateBody = if (rule.templateId == "custom" && rule.customTemplateBody.isNotBlank()) {
                rule.customTemplateBody
            } else {
                templates.firstOrNull { it.id == rule.templateId }?.body ?: "{sender}:\n{body}"
            }

            val formattedMessage = renderTemplate(
                template = templateBody,
                sender = sender,
                body = fullBody,
                simLabel = "سیم‌کارت $simSlotNumber",
                operator = operatorName,
                timestamp = timestamp
            )

            val targetSendSubId = resolveSendSubscriptionId(context, rule.sendViaSim, subId)
            val smsManager = getSmsManagerForSub(context, targetSendSubId)

            for (destination in rule.destinations) {
                val logId = UUID.randomUUID().toString()
                val initialDeleteOutcome = when {
                    !rule.autoDelete -> "KEPT"
                    immediateSilentDelete && isDefaultSmsApp -> "DELETED"
                    else -> "PENDING"
                }

                storage.upsertLog(
                    DeliveryLog(
                        id = logId,
                        timestamp = System.currentTimeMillis(),
                        ruleName = rule.name,
                        sourceSimSlot = simSlotNumber,
                        sender = sender,
                        destination = destination,
                        forwardedBody = formattedMessage,
                        status = "PENDING",
                        deleteOutcome = initialDeleteOutcome,
                        inboxRowId = insertedRowId
                    )
                )

                val sentIntent = Intent(context, SentStatusReceiver::class.java).apply {
                    this.action = SentStatusReceiver.ACTION_SMS_SENT
                    putExtra(SentStatusReceiver.EXTRA_LOG_ID, logId)
                    putExtra(SentStatusReceiver.EXTRA_INBOX_ROW_ID, insertedRowId)
                    putExtra(SentStatusReceiver.EXTRA_SHOULD_DELETE_ON_SUCCESS, deleteAfterSuccess && isDefaultSmsApp)
                    putExtra(SentStatusReceiver.EXTRA_ALREADY_DELETED, immediateSilentDelete && isDefaultSmsApp)
                }

                val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0

                val sentPendingIntent = PendingIntent.getBroadcast(
                    context,
                    logId.hashCode(),
                    sentIntent,
                    pendingFlags
                )

                try {
                    val parts = smsManager.divideMessage(formattedMessage)
                    val sentIntents = ArrayList<PendingIntent>(parts.size).apply {
                        repeat(parts.size) { add(sentPendingIntent) }
                    }
                    smsManager.sendMultipartTextMessage(destination, null, parts, sentIntents, null)
                } catch (e: Exception) {
                    storage.updateLogResult(
                        logId = logId,
                        status = "FAILED",
                        errorReason = e.localizedMessage ?: "خطا در فراخوانی SmsManager",
                        deleteOutcome = if (immediateSilentDelete && isDefaultSmsApp) "DELETED" else "SKIPPED_DUE_TO_FAIL"
                    )
                }
            }
        }
    }

    private fun extractSubscriptionId(intent: Intent): Int {
        val extras = intent.extras ?: return SubscriptionManager.INVALID_SUBSCRIPTION_ID
        val keys = listOf(
            "subscription",
            "android.telephony.extra.SUBSCRIPTION_INDEX",
            "sub_id",
            "simId"
        )
        for (key in keys) {
            if (extras.containsKey(key)) {
                val value = extras.getInt(key, SubscriptionManager.INVALID_SUBSCRIPTION_ID)
                if (value != SubscriptionManager.INVALID_SUBSCRIPTION_ID) return value
            }
        }
        return SubscriptionManager.getDefaultSmsSubscriptionId()
    }

    @SuppressLint("MissingPermission")
    private fun resolveSimSlot(context: Context, subId: Int): Pair<Int, String> {
        return try {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            val info = sm.getActiveSubscriptionInfo(subId)
            val slot = (info?.simSlotIndex ?: 0) + 1
            val carrier = info?.carrierName?.toString().orEmpty().ifBlank { "اپراتور $slot" }
            slot to carrier
        } catch (_: Exception) {
            1 to "اپراتور"
        }
    }

    @SuppressLint("MissingPermission")
    private fun resolveSendSubscriptionId(context: Context, sendViaSim: String, incomingSubId: Int): Int {
        if (sendViaSim == "same") return incomingSubId
        val desiredSlotIndex = if (sendViaSim == "sim2") 1 else 0
        return try {
            val sm = context.getSystemService(Context.TELEPHONY_SUBSCRIPTION_SERVICE) as SubscriptionManager
            sm.activeSubscriptionInfoList
                ?.firstOrNull { it.simSlotIndex == desiredSlotIndex }
                ?.subscriptionId
                ?: incomingSubId
        } catch (_: Exception) {
            incomingSubId
        }
    }

    private fun getSmsManagerForSub(context: Context, subId: Int): SmsManager {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subId)
        }
    }

    private fun insertToSystemInbox(
        context: Context,
        sender: String,
        body: String,
        timestamp: Long,
        subId: Int
    ): Long {
        return try {
            val values = ContentValues().apply {
                put(Telephony.Sms.ADDRESS, sender)
                put(Telephony.Sms.BODY, body)
                put(Telephony.Sms.DATE, timestamp)
                put(Telephony.Sms.READ, 0)
                put(Telephony.Sms.SEEN, 0)
                put(Telephony.Sms.SUBSCRIPTION_ID, subId)
            }
            val uri = context.contentResolver.insert(Telephony.Sms.Inbox.CONTENT_URI, values)
            uri?.lastPathSegment?.toLongOrNull() ?: -1L
        } catch (_: Exception) {
            -1L
        }
    }

    private fun matchesRule(rule: ForwardingRule, simKey: String, sender: String, body: String): Boolean {
        if (!rule.enabled) return false
        if (rule.sourceSim != "any" && rule.sourceSim != simKey) return false

        val s = sender.lowercase(Locale.ROOT)
        val b = body.lowercase(Locale.ROOT)

        when (rule.senderFilterMode) {
            "whitelist" -> if (rule.senderPatterns.isNotEmpty() &&
                rule.senderPatterns.none { s.contains(it.lowercase(Locale.ROOT)) }
            ) return false
            "blacklist" -> if (rule.senderPatterns.any { s.contains(it.lowercase(Locale.ROOT)) }) return false
        }

        when (rule.keywordFilterMode) {
            "contains_any" -> if (rule.keywords.isNotEmpty() &&
                rule.keywords.none { b.contains(it.lowercase(Locale.ROOT)) }
            ) return false
            "contains_all" -> if (rule.keywords.isNotEmpty() &&
                !rule.keywords.all { b.contains(it.lowercase(Locale.ROOT)) }
            ) return false
            "exclude" -> if (rule.keywords.any { b.contains(it.lowercase(Locale.ROOT)) }) return false
        }
        return true
    }

    private fun renderTemplate(
        template: String,
        sender: String,
        body: String,
        simLabel: String,
        operator: String,
        timestamp: Long
    ): String {
        val timeStr = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(timestamp))
        val dateStr = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(timestamp))
        return template
            .replace("{sender}", sender)
            .replace("{body}", body)
            .replace("{sim}", simLabel)
            .replace("{operator}", operator)
            .replace("{time}", timeStr)
            .replace("{date}", dateStr)
    }
}
