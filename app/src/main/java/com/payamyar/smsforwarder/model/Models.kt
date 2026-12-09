package com.payamyar.smsforwarder.model

data class MessageTemplate(
    val id: String,
    val name: String,
    val body: String
)

data class ForwardingRule(
    val id: String,
    val name: String,
    val enabled: Boolean,
    val sourceSim: String, // "sim1" | "sim2" | "any"
    val sendViaSim: String, // "same" | "sim1" | "sim2"
    val destinations: List<String>,
    val senderFilterMode: String, // "all" | "whitelist" | "blacklist"
    val senderPatterns: List<String>,
    val keywordFilterMode: String, // "all" | "contains_any" | "contains_all" | "exclude"
    val keywords: List<String>,
    val templateId: String,
    val customTemplateBody: String = "",
    val autoDelete: Boolean = false,
    val deleteOnlyOnSuccess: Boolean = true
)

data class DeliveryLog(
    val id: String,
    val timestamp: Long,
    val ruleName: String,
    val sourceSimSlot: Int, // 1 or 2
    val sender: String,
    val destination: String,
    val forwardedBody: String,
    val status: String, // "PENDING" | "SUCCESS" | "FAILED"
    val errorReason: String? = null,
    val deleteOutcome: String = "KEPT", // "DELETED" | "KEPT" | "SKIPPED_DUE_TO_FAIL"
    val inboxRowId: Long = -1L
)
