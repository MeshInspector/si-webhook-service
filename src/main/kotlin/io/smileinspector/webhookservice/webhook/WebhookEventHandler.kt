package io.smileinspector.webhookservice.webhook

import io.github.oshai.kotlinlogging.KotlinLogging
import io.smileinspector.webhookservice.consumer.DomainEventHandler
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.event.AccountAwareEvent
import io.smileinspector.webhookservice.event.BaseEvent
import io.smileinspector.webhookservice.repository.WebhookConfigurationsRepository
import jakarta.inject.Singleton

private val logger = KotlinLogging.logger {}

@Singleton
open class WebhookEventHandler(
    private val repository: WebhookConfigurationsRepository,
    private val sender: WebhookSender,
) : DomainEventHandler {

    override suspend fun handle(event: BaseEvent) {
        val type = WebhookEventType.fromDetailType(event.eventType) ?: return
        if (event !is AccountAwareEvent) {
            logger.debug { "Skipping ${event.eventType} event ${event.eventId} without account" }
            return
        }

        val configuration = repository.find(event.accountUid, type)
        if (configuration == null) {
            logger.debug { "No $type webhook for account ${event.accountUid}" }
            return
        }
        if (sender.send(configuration, event)) {
            logger.info { "Delivered $type webhook for account ${event.accountUid}" }
        }
    }
}
