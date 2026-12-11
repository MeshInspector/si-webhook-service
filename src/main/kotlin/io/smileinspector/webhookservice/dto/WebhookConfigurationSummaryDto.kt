package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class WebhookConfigurationSummaryDto(
    val eventType: String,
    val url: String,
    val maskedToken: String,
    val createdAt: String,
    val updatedAt: String,
)
