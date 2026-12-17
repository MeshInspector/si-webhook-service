package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable

@Serdeable
data class WebhookTestResultDto(
    val status: String,
    val attempts: Int,
    val httpStatus: Int?,
    val error: String?,
    val durationMs: Long,
)
