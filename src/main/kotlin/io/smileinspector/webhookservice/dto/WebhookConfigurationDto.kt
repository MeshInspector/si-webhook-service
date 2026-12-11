package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class WebhookConfigurationDto(
    val eventType: String,
    val url: String,
    val token: String,
    val maskedToken: String,
    val createdAt: String,
    val updatedAt: String,
)
