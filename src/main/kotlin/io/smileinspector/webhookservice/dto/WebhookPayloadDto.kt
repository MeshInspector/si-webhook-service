package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable
import io.smileinspector.webhookservice.event.EventData
import java.util.UUID

@Serdeable
data class WebhookPayloadDto(
    val eventId: UUID,
    val eventType: String,
    val accountUid: UUID,
    val time: String,
    val version: Int,
    val data: EventData,
)
