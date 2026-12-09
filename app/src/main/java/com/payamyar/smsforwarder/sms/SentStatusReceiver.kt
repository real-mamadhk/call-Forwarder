package com.payamyar.smsforwarder.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SmsManager
import com.payamyar.smsforwarder.data.RuleStorage

class SentStatusReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_SMS_SENT) return

        val logId = intent.getStringExtra(EXTRA_LOG_ID) ?: return
        val inboxRowId = intent.getLongExtra(EXTRA_INBOX_ROW_ID, -1L)
        val shouldDeleteOnSuccess = intent.getBooleanExtra(EXTRA_SHOULD_DELETE_ON_SUCCESS, false)
        val alreadyDeleted = intent.getBooleanExtra(EXTRA_ALREADY_DELETED, false)

        val storage = RuleStorage(context)

        if (resultCode == Activity.RESULT_OK) {
            var deleteOutcome = if (alreadyDeleted) "DELETED" else "KEPT"

            // حذف فوری از صندوق گوشی اصلی بلافاصله پس از تایید ارسال موفق
            if (shouldDeleteOnSuccess && inboxRowId > 0L) {
                val deletedRows = context.contentResolver.delete(
                    Telephony.Sms.CONTENT_URI,
                    "${Telephony.Sms._ID} = ?",
                    arrayOf(inboxRowId.toString())
                )
                deleteOutcome = if (deletedRows > 0) "DELETED" else "KEPT"
            }

            storage.updateLogResult(
                logId = logId,
                status = "SUCCESS",
                errorReason = null,
                deleteOutcome = deleteOutcome
            )
        } else {
            val reason = when (resultCode) {
                SmsManager.RESULT_ERROR_NO_SERVICE -> "خطای آنتن‌دهی شبکه (RESULT_ERROR_NO_SERVICE)"
                SmsManager.RESULT_ERROR_RADIO_OFF -> "سیم‌کارت خاموش یا حالت پرواز فعال است (RESULT_ERROR_RADIO_OFF)"
                SmsManager.RESULT_ERROR_NULL_PDU -> "خطای بسته پیامک (RESULT_ERROR_NULL_PDU)"
                else -> "ارسال توسط اپراتور رد شد (احتمال اتمام شارژ / خطای شبکه)"
            }

            storage.updateLogResult(
                logId = logId,
                status = "FAILED",
                errorReason = reason,
                deleteOutcome = if (alreadyDeleted) "DELETED" else "SKIPPED_DUE_TO_FAIL"
            )
        }
    }

    companion object {
        const val ACTION_SMS_SENT = "com.payamyar.smsforwarder.SMS_SENT"
        const val EXTRA_LOG_ID = "extra_log_id"
        const val EXTRA_INBOX_ROW_ID = "extra_inbox_row_id"
        const val EXTRA_SHOULD_DELETE_ON_SUCCESS = "extra_should_delete_on_success"
        const val EXTRA_ALREADY_DELETED = "extra_already_deleted"
    }
}
