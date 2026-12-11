package io.smileinspector.webhookservice.consumer

import io.github.oshai.kotlinlogging.KotlinLogging
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.event.AccountAwareEvent
import io.smileinspector.webhookservice.event.BaseEvent
import io.smileinspector.webhookservice.event.DomainEventParser
import io.smileinspector.webhookservice.webhook.WebhookEventHandler
import jakarta.inject.Singleton
import kotlinx.coroutines.slf4j.MDCContext
import kotlinx.coroutines.withContext
import org.slf4j.MDC

private val logger = KotlinLogging.logger {}

private const val KEY_EVENT_ID = "event.id"
private const val KEY_EVENT_TYPE = "event.type"
private const val KEY_ACCOUNT_UID = "account.uid"

@Singleton
open class DomainEventProcessor(
    private val parser: DomainEventParser,
    webhookEventHandler: WebhookEventHandler,
) {

    private val handlerByEventType: Map<String, DomainEventHandler> =
        WebhookEventType.entries.associate { it.detailType to webhookEventHandler }

    open suspend fun process(body: String) {
        val event = parser.parse(body) ?: return
        val handler = handlerByEventType[event.eventType]
        if (handler == null) {
            logger.debug { "No handler for ${event.eventType}, skipping event ${event.eventId}" }
            return
        }
        withContext(MDCContext(MDC.getCopyOfContextMap().orEmpty() + mdcOf(event))) {
            handler.handle(event)
        }
    }

    private fun mdcOf(event: BaseEvent): Map<String, String> = buildMap {
        put(KEY_EVENT_ID, event.eventId.toString())
        put(KEY_EVENT_TYPE, event.eventType)
        if (event is AccountAwareEvent) put(KEY_ACCOUNT_UID, event.accountUid.toString())
    }
}
