package io.smileinspector.webhookservice.dto

import io.micronaut.serde.annotation.Serdeable
import jakarta.validation.constraints.NotBlank

@Serdeable
data class SaveWebhookConfigurationRequestDto(
    @field:NotBlank(message = "URL is required")
    val url: String,
)
