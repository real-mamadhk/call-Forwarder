package com.payamyar.smsforwarder.data

import android.content.Context
import com.payamyar.smsforwarder.model.DeliveryLog
import com.payamyar.smsforwarder.model.ForwardingRule
import com.payamyar.smsforwarder.model.MessageTemplate
import org.json.JSONArray
import org.json.JSONObject

class RuleStorage(context: Context) {
    private val prefs = context.getSharedPreferences("payamyar_prefs", Context.MODE_PRIVATE)

    init {
        if (!prefs.contains(KEY_CONFIG_JSON)) {
            prefs.edit().putString(KEY_CONFIG_JSON, INITIAL_SEED_JSON).apply()
        }
    }

    fun getTemplates(): List<MessageTemplate> {
        val root = JSONObject(prefs.getString(KEY_CONFIG_JSON, INITIAL_SEED_JSON) ?: INITIAL_SEED_JSON)
        val arr = root.optJSONArray("templates") ?: return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            MessageTemplate(
                id = o.optString("id"),
                name = o.optString("name"),
                body = o.optString("body")
            )
        }
    }

    fun getRules(): List<ForwardingRule> {
        val root = JSONObject(prefs.getString(KEY_CONFIG_JSON, INITIAL_SEED_JSON) ?: INITIAL_SEED_JSON)
        val arr = root.optJSONArray("rules") ?: return emptyList()
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            ForwardingRule(
                id = o.optString("id"),
                name = o.optString("name"),
                enabled = o.optBoolean("enabled", true),
                sourceSim = o.optString("sourceSim", "any"),
                sendViaSim = o.optString("sendViaSim", "same"),
                destinations = o.optJSONArray("destinations").toStringList(),
                senderFilterMode = o.optString("senderFilterMode", "all"),
                senderPatterns = o.optJSONArray("senderPatterns").toStringList(),
                keywordFilterMode = o.optString("keywordFilterMode", "all"),
                keywords = o.optJSONArray("keywords").toStringList(),
                templateId = o.optString("templateId", "tpl_full"),
                customTemplateBody = o.optString("customTemplateBody", ""),
                autoDelete = o.optBoolean("autoDelete", false),
                deleteOnlyOnSuccess = o.optBoolean("deleteOnlyOnSuccess", true)
            )
        }
    }

    fun saveRules(rules: List<ForwardingRule>) {
        val root = JSONObject(prefs.getString(KEY_CONFIG_JSON, INITIAL_SEED_JSON) ?: INITIAL_SEED_JSON)
        val arr = JSONArray()
        rules.forEach { r ->
            arr.put(JSONObject().apply {
                put("id", r.id)
                put("name", r.name)
                put("enabled", r.enabled)
                put("sourceSim", r.sourceSim)
                put("sendViaSim", r.sendViaSim)
                put("destinations", JSONArray(r.destinations))
                put("senderFilterMode", r.senderFilterMode)
                put("senderPatterns", JSONArray(r.senderPatterns))
                put("keywordFilterMode", r.keywordFilterMode)
                put("keywords", JSONArray(r.keywords))
                put("templateId", r.templateId)
                put("customTemplateBody", r.customTemplateBody)
                put("autoDelete", r.autoDelete)
                put("deleteOnlyOnSuccess", r.deleteOnlyOnSuccess)
            })
        }
        root.put("rules", arr)
        prefs.edit().putString(KEY_CONFIG_JSON, root.toString()).apply()
    }

    fun saveTemplates(templates: List<MessageTemplate>) {
        val root = JSONObject(prefs.getString(KEY_CONFIG_JSON, INITIAL_SEED_JSON) ?: INITIAL_SEED_JSON)
        val arr = JSONArray()
        templates.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("body", t.body)
            })
        }
        root.put("templates", arr)
        prefs.edit().putString(KEY_CONFIG_JSON, root.toString()).apply()
    }

    fun getLogs(): List<DeliveryLog> {
        val raw = prefs.getString(KEY_LOGS_JSON, "[]") ?: "[]"
        val arr = JSONArray(raw)
        return List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            DeliveryLog(
                id = o.optString("id"),
                timestamp = o.optLong("timestamp"),
                ruleName = o.optString("ruleName"),
                sourceSimSlot = o.optInt("sourceSimSlot", 1),
                sender = o.optString("sender"),
                destination = o.optString("destination"),
                forwardedBody = o.optString("forwardedBody"),
                status = o.optString("status", "PENDING"),
                errorReason = o.optString("errorReason").ifBlank { null },
                deleteOutcome = o.optString("deleteOutcome", "KEPT"),
                inboxRowId = o.optLong("inboxRowId", -1L)
            )
        }
    }

    fun upsertLog(log: DeliveryLog) {
        val list = getLogs().toMutableList()
        val idx = list.indexOfFirst { it.id == log.id }
        if (idx >= 0) list[idx] = log else list.add(0, log)
        val trimmed = list.take(200)
        val arr = JSONArray()
        trimmed.forEach { l ->
            arr.put(JSONObject().apply {
                put("id", l.id)
                put("timestamp", l.timestamp)
                put("ruleName", l.ruleName)
                put("sourceSimSlot", l.sourceSimSlot)
                put("sender", l.sender)
                put("destination", l.destination)
                put("forwardedBody", l.forwardedBody)
                put("status", l.status)
                put("errorReason", l.errorReason ?: "")
                put("deleteOutcome", l.deleteOutcome)
                put("inboxRowId", l.inboxRowId)
            })
        }
        prefs.edit().putString(KEY_LOGS_JSON, arr.toString()).apply()
    }

    fun updateLogResult(logId: String, status: String, errorReason: String?, deleteOutcome: String) {
        val current = getLogs().firstOrNull { it.id == logId } ?: return
        upsertLog(current.copy(status = status, errorReason = errorReason, deleteOutcome = deleteOutcome))
    }

    private fun JSONArray?.toStringList(): List<String> {
        if (this == null) return emptyList()
        return List(length()) { optString(it) }.filter { it.isNotBlank() }
    }

    companion object {
        private const val KEY_CONFIG_JSON = "config_json"
        private const val KEY_LOGS_JSON = "delivery_logs_json"

        // قوانین و قالب‌های تنظیم‌شده توسط شما به‌صورت خودکار اینجا قرار گرفته‌اند:
        private val INITIAL_SEED_JSON = """
{
  "version": 1,
  "generatedAt": "2026-12-09T11:14:44.746Z",
  "sims": [
    {
      "slotIndex": 0,
      "label": "سیم‌کارت ۱",
      "operator": "همراه اول",
      "phoneNumber": "09123456789"
    },
    {
      "slotIndex": 1,
      "label": "سیم‌کارت ۲",
      "operator": "ایرانسل",
      "phoneNumber": "09359876543"
    }
  ],
  "templates": [
    {
      "id": "tpl_full",
      "name": "قالب کامل مخابراتی",
      "body": "دریافتی روی {sim} ({operator})\nاز: {sender}\nزمان: {time}\n---\n{body}"
    },
    {
      "id": "tpl_otp",
      "name": "قالب فشرده کد تایید و بانکی",
      "body": "[{sim}] {sender}:\n{body}"
    },
    {
      "id": "tpl_clean",
      "name": "قالب ساده بدون زمان",
      "body": "فرستنده: {sender}\n{body}"
    }
  ],
  "rules": [
    {
      "id": "rule_sim2_all",
      "name": "همه پیامک‌های سیم‌کارت ۲ (با حذف فوری)",
      "enabled": true,
      "sourceSim": "sim2",
      "sendViaSim": "same",
      "destinations": [
        "09121112233"
      ],
      "senderFilterMode": "all",
      "senderPatterns": [],
      "keywordFilterMode": "all",
      "keywords": [],
      "templateId": "tpl_full",
      "customTemplateBody": "",
      "autoDelete": true,
      "deleteOnlyOnSuccess": true
    },
    {
      "id": "rule_bank_otp",
      "name": "پیامک‌های بانکی و رمز پویا به دو شماره",
      "enabled": true,
      "sourceSim": "any",
      "sendViaSim": "sim1",
      "destinations": [
        "09121112233",
        "09194445566"
      ],
      "senderFilterMode": "all",
      "senderPatterns": [],
      "keywordFilterMode": "contains_any",
      "keywords": [
        "رمز",
        "کد تایید",
        "برداشت",
        "واریز"
      ],
      "templateId": "tpl_otp",
      "customTemplateBody": "",
      "autoDelete": true,
      "deleteOnlyOnSuccess": true
    },
    {
      "id": "rule_sim1_work",
      "name": "پیام‌های کاری سیم‌کارت ۱ (بدون حذف)",
      "enabled": false,
      "sourceSim": "sim1",
      "sendViaSim": "sim1",
      "destinations": [
        "09357778899"
      ],
      "senderFilterMode": "whitelist",
      "senderPatterns": [
        "09120001122",
        "ParsShop"
      ],
      "keywordFilterMode": "all",
      "keywords": [],
      "templateId": "tpl_clean",
      "customTemplateBody": "",
      "autoDelete": false,
      "deleteOnlyOnSuccess": true
    }
  ]
}
        """.trimIndent()
    }
}
