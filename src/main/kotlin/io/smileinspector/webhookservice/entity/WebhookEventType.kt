package io.smileinspector.webhookservice.entity

import io.smileinspector.webhookservice.event.DomainEventTypes

enum class WebhookEventType(val detailType: String) {
    CASE_CREATED(DomainEventTypes.CASE_CREATED),
    CASE_FILES_CHANGED(DomainEventTypes.CASE_FILES_CHANGED),
    REVISION_REJECTED(DomainEventTypes.REVISION_REJECTED),
    REVISION_APPROVED(DomainEventTypes.REVISION_APPROVED),
    CASE_STATUS_CHANGED(DomainEventTypes.CASE_STATUS_CHANGED),
    CASE_LOCKED(DomainEventTypes.CASE_LOCKED),
    CASE_UNLOCKED(DomainEventTypes.CASE_UNLOCKED);

    companion object {
        private val byDetailType = entries.associateBy { it.detailType }

        fun fromDetailType(detailType: String): WebhookEventType? = byDetailType[detailType]
    }
}
