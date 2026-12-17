package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class WebhookDeliveryListResponseDto(
    val items: List<WebhookDeliveryDto>,
    val nextCursor: String?,
)
