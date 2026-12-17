package io.smileinspector.webhookservice.service

import io.smileinspector.webhookservice.auth.context.UserSecurityContext
import io.smileinspector.webhookservice.dto.WebhookConfigurationDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationSummaryDto
import io.smileinspector.webhookservice.dto.WebhookDeliveryDto
import io.smileinspector.webhookservice.dto.WebhookDeliveryListResponseDto
import io.smileinspector.webhookservice.dto.WebhookTestResultDto
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookDelivery
import io.smileinspector.webhookservice.entity.WebhookDeliveryStatus
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.exception.ObjectNotFoundException
import io.smileinspector.webhookservice.repository.WebhookConfigurationsRepository
import io.smileinspector.webhookservice.repository.WebhookDeliveriesRepository
import io.smileinspector.webhookservice.webhook.WebhookEventHandler
import io.smileinspector.webhookservice.webhook.WebhookSender
import io.smileinspector.webhookservice.webhook.WebhookUrlValidator
import io.smileinspector.webhookservice.webhook.testEvent
import java.time.Duration
import jakarta.inject.Singleton
import java.time.Instant
import java.util.UUID

private const val WEBHOOK_TOKEN_PREFIX = "whk-"
private const val MAX_DELIVERIES_PAGE_SIZE = 100

@Singleton
open class WebhookConfigurationsService(
    private val repository: WebhookConfigurationsRepository,
    private val deliveriesRepository: WebhookDeliveriesRepository,
    private val userSecurityContext: UserSecurityContext,
    private val urlValidator: WebhookUrlValidator,
    private val sender: WebhookSender,
    private val eventHandler: WebhookEventHandler,
) {

    fun getEventTypes(): List<String> = WebhookEventType.entries.map { it.name }

    open suspend fun findByAccount(
        accountUid: UUID = userSecurityContext.getAccountUid(),
    ): List<WebhookConfigurationSummaryDto> =
        repository.findByAccountUid(accountUid)
            .sortedBy { WebhookEventType.valueOf(it.eventType).ordinal }
            .map { it.toSummaryDto() }

    open suspend fun get(
        eventType: String,
        accountUid: UUID = userSecurityContext.getAccountUid(),
    ): WebhookConfigurationDto {
        val type = parseEventType(eventType)
        return findOrThrow(accountUid, type).toDto()
    }

    open suspend fun save(
        eventType: String,
        url: String,
        accountUid: UUID = userSecurityContext.getAccountUid(),
    ): WebhookConfigurationDto {
        val type = parseEventType(eventType)
        val validatedUrl = urlValidator.validate(url)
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

    open suspend fun delete(
        eventType: String,
        accountUid: UUID = userSecurityContext.getAccountUid(),
    ) {
        val type = parseEventType(eventType)
        repository.delete(accountUid, type)
            ?: throw ObjectNotFoundException("Webhook configuration not found: $type")
    }

    open suspend fun findDeliveries(
        accountUid: UUID,
        eventType: String?,
        status: String?,
        cursor: String?,
        limit: Int,
    ): WebhookDeliveryListResponseDto {
        val type = eventType?.let { parseEventType(it) }
        val deliveryStatus = status?.let { parseDeliveryStatus(it) }
        val pageSize = limit.coerceIn(1, MAX_DELIVERIES_PAGE_SIZE)
        val found = deliveriesRepository.findByAccountUid(
            accountUid, type?.name, deliveryStatus?.name, cursor, pageSize + 1,
        )
        val page = found.take(pageSize)
        return WebhookDeliveryListResponseDto(
            items = page.map { it.toDto() },
            nextCursor = if (found.size > pageSize) page.last().deliveryId else null,
        )
    }

    open suspend fun sendTest(
        eventType: String,
        accountUid: UUID = userSecurityContext.getAccountUid(),
    ): WebhookTestResultDto {
        val type = parseEventType(eventType)
        val configuration = findOrThrow(accountUid, type)
        val startedAt = Instant.now()
        val result = sender.send(configuration, testEvent(type, accountUid), test = true)
        return WebhookTestResultDto(
            status = result.status.name,
            attempts = result.attempts,
            httpStatus = result.httpStatus,
            error = result.error,
            durationMs = Duration.between(startedAt, Instant.now()).toMillis(),
        )
    }

    open suspend fun resendDelivery(accountUid: UUID, deliveryId: String): WebhookDeliveryDto {
        val delivery = deliveriesRepository.find(accountUid, deliveryId)
            ?: throw ObjectNotFoundException("Webhook delivery not found: $deliveryId")
        val payload = delivery.payload
            ?: throw IllegalArgumentException("Webhook delivery $deliveryId has no saved event to resend")
        val configuration = findOrThrow(accountUid, parseEventType(delivery.eventType))
        return eventHandler.resend(configuration, UUID.fromString(delivery.eventId), payload).toDto()
    }

    private suspend fun findOrThrow(accountUid: UUID, type: WebhookEventType): WebhookConfiguration =
        repository.find(accountUid, type) ?: throw ObjectNotFoundException("Webhook configuration not found: $type")

    private fun parseEventType(raw: String): WebhookEventType =
        WebhookEventType.entries.firstOrNull { it.name == raw }
            ?: throw IllegalArgumentException(
                "Unknown webhook event type: $raw. Supported: ${getEventTypes().joinToString()}"
            )

    private fun parseDeliveryStatus(raw: String): WebhookDeliveryStatus =
        WebhookDeliveryStatus.entries.firstOrNull { it.name == raw }
            ?: throw IllegalArgumentException(
                "Unknown delivery status: $raw. Supported: ${WebhookDeliveryStatus.entries.joinToString()}"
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

    private fun WebhookDelivery.toDto() = WebhookDeliveryDto(
        deliveryId = deliveryId,
        eventId = eventId,
        eventType = eventType,
        url = url,
        status = status,
        attempts = attempts,
        httpStatus = httpStatus,
        error = error,
        durationMs = durationMs,
        createdAt = createdAt,
        resendable = payload != null,
    )
}
