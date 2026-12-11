package io.smileinspector.webhookservice.event

import java.util.UUID

abstract class BaseEvent {
    abstract val eventType: String
    abstract val eventId: UUID
    abstract val time: String
    abstract val version: Int
    abstract val data: EventData
}
