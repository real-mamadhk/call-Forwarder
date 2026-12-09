package com.payamyar.smsforwarder.sms

import android.app.Activity
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.IBinder

/**
 * کامپوننت‌های الزامی سیستم‌عامل اندروید تا اپلیکیشن بتواند به عنوان
 * برنامه پیش‌فرض پیامک (RoleManager.ROLE_SMS) انتخاب شده و پیامک‌ها را بلافاصله پاک کند.
 */
class MmsDeliverReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // دریافت MMS جهت سازگاری با استاندارد Default SMS Role
    }
}

class HeadlessSmsSendService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null
}

class ComposeSmsActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        finish()
    }
}
