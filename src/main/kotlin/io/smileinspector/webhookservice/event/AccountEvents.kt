package io.smileinspector.webhookservice.event

import java.util.UUID

data class CaseCreatedEvent(
    override val eventId: UUID,
    override val accountUid: UUID,
    override val time: String,
    override val version: Int,
    override val data: CaseData,
) : AccountAwareEvent() {
    override val eventType = DomainEventTypes.CASE_CREATED
}

data class CaseFilesChangedEvent(
    override val eventId: UUID,
    override val accountUid: UUID,
    override val time: String,
    override val version: Int,
    override val data: CaseData,
) : AccountAwareEvent() {
    override val eventType = DomainEventTypes.CASE_FILES_CHANGED
}

data class CaseStatusChangedEvent(
    override val eventId: UUID,
    override val accountUid: UUID,
    override val time: String,
    override val version: Int,
    override val data: CaseStatusChangedData,
) : AccountAwareEvent() {
    override val eventType = DomainEventTypes.CASE_STATUS_CHANGED
}

data class CaseLockedEvent(
    override val eventId: UUID,
    override val accountUid: UUID,
    override val time: String,
    override val version: Int,
    override val data: CaseLockData,
) : AccountAwareEvent() {
    override val eventType = DomainEventTypes.CASE_LOCKED
}

data class CaseUnlockedEvent(
    override val eventId: UUID,
    override val accountUid: UUID,
    override val time: String,
    override val version: Int,
    override val data: CaseLockData,
) : AccountAwareEvent() {
    override val eventType = DomainEventTypes.CASE_UNLOCKED
}

data class RevisionApprovedEvent(
    override val eventId: UUID,
    override val accountUid: UUID,
    override val time: String,
    override val version: Int,
    override val data: RevisionApprovedData,
) : AccountAwareEvent() {
    override val eventType = DomainEventTypes.REVISION_APPROVED
}

data class RevisionRejectedEvent(
    override val eventId: UUID,
    override val accountUid: UUID,
    override val time: String,
    override val version: Int,
    override val data: RevisionRejectedData,
) : AccountAwareEvent() {
    override val eventType = DomainEventTypes.REVISION_REJECTED
}
