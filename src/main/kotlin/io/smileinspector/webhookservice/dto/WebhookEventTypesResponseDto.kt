package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class WebhookEventTypesResponseDto(
    val items: List<String>,
)
