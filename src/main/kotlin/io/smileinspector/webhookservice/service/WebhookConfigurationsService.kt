package io.smileinspector.webhookservice.service

import io.smileinspector.webhookservice.auth.context.UserSecurityContext
import io.smileinspector.webhookservice.dto.WebhookConfigurationDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationSummaryDto
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.exception.ObjectNotFoundException
import io.smileinspector.webhookservice.repository.WebhookConfigurationsRepository
import io.smileinspector.webhookservice.webhook.WebhookUrlValidator
import jakarta.inject.Singleton
import java.time.Instant
import java.util.UUID

private const val WEBHOOK_TOKEN_PREFIX = "whk-"

@Singleton
open class WebhookConfigurationsService(
    private val repository: WebhookConfigurationsRepository,
    private val userSecurityContext: UserSecurityContext,
    private val urlValidator: WebhookUrlValidator,
) {

    fun getEventTypes(): List<String> = WebhookEventType.entries.map { it.name }

    open suspend fun findForCurrentAccount(): List<WebhookConfigurationSummaryDto> =
        repository.findByAccountUid(userSecurityContext.getAccountUid())
            .sortedBy { WebhookEventType.valueOf(it.eventType).ordinal }
            .map { it.toSummaryDto() }

    open suspend fun get(eventType: String): WebhookConfigurationDto {
        val type = parseEventType(eventType)
        return findOrThrow(userSecurityContext.getAccountUid(), type).toDto()
    }

    open suspend fun save(eventType: String, url: String): WebhookConfigurationDto {
        val type = parseEventType(eventType)
        val validatedUrl = urlValidator.validate(url)
        val accountUid = userSecurityContext.getAccountUid()
        val userUid = userSecurityContext.getCurrentUserUid().toString()
        val now = Instant.now().toString()
        val existing = repository.find(accountUid, type)

        val configuration = WebhookConfiguration(
            accountUid = accountUid.toString(),
            eventType = type.name,
            url = validatedUrl,
            token = generateToken(),
            createdAt = existing?.createdAt ?: now,
            createdByUid = existing?.createdByUid ?: userUid,
            updatedAt = now,
            updatedByUid = userUid,
        )
        return repository.save(configuration).toDto()
    }

    open suspend fun delete(eventType: String) {
        val type = parseEventType(eventType)
        repository.delete(userSecurityContext.getAccountUid(), type)
            ?: throw ObjectNotFoundException("Webhook configuration not found: $type")
    }

    private suspend fun findOrThrow(accountUid: UUID, type: WebhookEventType): WebhookConfiguration =
        repository.find(accountUid, type) ?: throw ObjectNotFoundException("Webhook configuration not found: $type")

    private fun parseEventType(raw: String): WebhookEventType =
        WebhookEventType.entries.firstOrNull { it.name == raw }
            ?: throw IllegalArgumentException(
                "Unknown webhook event type: $raw. Supported: ${getEventTypes().joinToString()}"
            )

    private fun generateToken(): String =
        WEBHOOK_TOKEN_PREFIX + UUID.randomUUID().toString().replace("-", "").uppercase()

    private fun maskToken(token: String): String =
        WEBHOOK_TOKEN_PREFIX + "****" + token.takeLast(4)

    private fun WebhookConfiguration.toSummaryDto() = WebhookConfigurationSummaryDto(
        eventType = eventType,
        url = url,
        maskedToken = maskToken(token),
        createdAt = createdAt,
        updatedAt = updatedAt,
    )

    private fun WebhookConfiguration.toDto() = WebhookConfigurationDto(
        eventType = eventType,
        url = url,
        token = token,
        maskedToken = maskToken(token),
        createdAt = createdAt,
        updatedAt = updatedAt,
    )
}
