package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class WebhookDeliveryDto(
    val deliveryId: String,
    val eventId: String,
    val eventType: String,
    val url: String,
    val status: String,
    val attempts: Int,
    val httpStatus: Int?,
    val error: String?,
    val durationMs: Long,
    val createdAt: String,
    val resendable: Boolean,
)
