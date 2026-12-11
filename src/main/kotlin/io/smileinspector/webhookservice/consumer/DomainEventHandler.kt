package io.smileinspector.webhookservice.consumer

import io.smileinspector.webhookservice.event.BaseEvent

interface DomainEventHandler {
    suspend fun handle(event: BaseEvent)
}
