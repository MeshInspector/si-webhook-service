package io.smileinspector.webhookservice.event

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.json.JsonMapper
import io.micronaut.json.tree.JsonNode
import jakarta.inject.Singleton
import java.util.UUID

private val logger = KotlinLogging.logger {}

@Singleton
class DomainEventParser(
    private val jsonMapper: JsonMapper,
) {

    private val accountEventFactories: Map<String, AccountEventFactory<*>> = mapOf(
        DomainEventTypes.CASE_CREATED to accountEvent(::CaseCreatedEvent),
        DomainEventTypes.CASE_FILES_CHANGED to accountEvent(::CaseFilesChangedEvent),
        DomainEventTypes.CASE_STATUS_CHANGED to accountEvent(::CaseStatusChangedEvent),
        DomainEventTypes.CASE_LOCKED to accountEvent(::CaseLockedEvent),
        DomainEventTypes.CASE_UNLOCKED to accountEvent(::CaseUnlockedEvent),
        DomainEventTypes.REVISION_APPROVED to accountEvent(::RevisionApprovedEvent),
        DomainEventTypes.REVISION_REJECTED to accountEvent(::RevisionRejectedEvent),
    )

    fun parse(body: String): BaseEvent? {
        val envelope = jsonMapper.readValue(body, EventBridgeEnvelope::class.java)
        val factory = accountEventFactories[envelope.detailType] ?: return null
        val detail = jsonMapper.readValueFromTree(envelope.detail, AccountEventDetail::class.java)
        if (detail.accountUid == null) {
            logger.warn { "Skipping ${envelope.detailType} event ${detail.eventId} without accountUid" }
            return null
        }
        return factory.create(detail.eventId, detail.accountUid, envelope.time, detail.version, detail.data)
    }

    private inline fun <reified D : EventData> accountEvent(
        noinline constructor: (UUID, UUID, String, Int, D) -> AccountAwareEvent,
    ) = AccountEventFactory(D::class.java, constructor)

    private inner class AccountEventFactory<D : EventData>(
        private val dataType: Class<D>,
        private val constructor: (UUID, UUID, String, Int, D) -> AccountAwareEvent,
    ) {
        fun create(eventId: UUID, accountUid: UUID, time: String, version: Int, data: JsonNode): AccountAwareEvent =
            constructor(eventId, accountUid, time, version, jsonMapper.readValueFromTree(data, dataType))
    }
}
