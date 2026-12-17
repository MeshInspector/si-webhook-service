package io.smileinspector.webhookservice.webhook

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.webhookservice.consumer.DomainEventHandler
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookDelivery
import io.smileinspector.webhookservice.entity.WebhookDeliveryStatus
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.event.AccountAwareEvent
import io.smileinspector.webhookservice.event.BaseEvent
import io.smileinspector.webhookservice.repository.WebhookConfigurationsRepository
import io.smileinspector.webhookservice.repository.WebhookDeliveriesRepository
import jakarta.inject.Singleton
import kotlinx.coroutines.CancellationException
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.UUID

private val logger = KotlinLogging.logger {}

private const val MAX_ERROR_LENGTH = 500

// Fixed millis keep the sort key in time order; Instant.toString() drops a zero fraction.
private val DELIVERY_TIME_FORMAT: DateTimeFormatter =
    DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'").withZone(ZoneOffset.UTC)

@Singleton
open class WebhookEventHandler(
    private val repository: WebhookConfigurationsRepository,
    private val deliveriesRepository: WebhookDeliveriesRepository,
    private val sender: WebhookSender,
    @Property(name = "webhook-deliveries.retention") private val retention: Duration,
) : DomainEventHandler {

    override suspend fun handle(event: BaseEvent) {
        val type = WebhookEventType.fromDetailType(event.eventType) ?: return
        if (event !is AccountAwareEvent) {
            logger.debug { "Skipping ${event.eventType} event ${event.eventId} without account" }
            return
        }

        val configuration = repository.find(event.accountUid, type)
        if (configuration == null) {
            logger.info { "Skipping $type event ${event.eventId}: no webhook for account ${event.accountUid}" }
            return
        }
        val startedAt = Instant.now()
        val result = sender.send(configuration, event)
        if (result.status == WebhookDeliveryStatus.DELIVERED) {
            logger.info { "Delivered $type webhook for account ${event.accountUid}" }
        }
        record(configuration, event.eventId, result, startedAt)
    }

    open suspend fun resend(configuration: WebhookConfiguration, eventId: UUID, payload: String): WebhookDelivery {
        val startedAt = Instant.now()
        val result = sender.resend(configuration, eventId, payload)
        logger.info { "Resent ${configuration.eventType} event $eventId for account ${configuration.accountUid}: ${result.status}" }
        return record(configuration, eventId, result, startedAt)
    }

    // A failed write must not fail the message, or SQS redelivers it and the webhook is sent again.
    private suspend fun record(
        configuration: WebhookConfiguration,
        eventId: UUID,
        result: DeliveryResult,
        startedAt: Instant,
    ): WebhookDelivery {
        val createdAt = DELIVERY_TIME_FORMAT.format(startedAt)
        val delivery = WebhookDelivery(
            accountUid = configuration.accountUid,
            deliveryId = "$createdAt#$eventId",
            eventId = eventId.toString(),
            eventType = configuration.eventType,
            url = configuration.url,
            status = result.status.name,
            attempts = result.attempts,
            httpStatus = result.httpStatus,
            error = result.error?.take(MAX_ERROR_LENGTH),
            durationMs = Duration.between(startedAt, Instant.now()).toMillis(),
            createdAt = createdAt,
            expiresAt = startedAt.plus(retention).epochSecond,
            payload = result.payload,
        )
        try {
            deliveriesRepository.save(delivery)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.error(e) { "Failed to record ${configuration.eventType} delivery for account ${configuration.accountUid}" }
        }
        return delivery
    }
}
