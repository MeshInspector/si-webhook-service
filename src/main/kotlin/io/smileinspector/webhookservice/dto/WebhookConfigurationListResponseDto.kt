package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class WebhookConfigurationListResponseDto(
    val items: List<WebhookConfigurationSummaryDto>,
)
