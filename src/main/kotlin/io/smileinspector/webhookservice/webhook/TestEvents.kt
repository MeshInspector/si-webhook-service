package io.smileinspector.webhookservice.webhook

import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.event.AccountAwareEvent
import io.smileinspector.webhookservice.event.CaseCreatedEvent
import io.smileinspector.webhookservice.event.CaseData
import io.smileinspector.webhookservice.event.CaseFilesChangedEvent
import io.smileinspector.webhookservice.event.CaseLockData
import io.smileinspector.webhookservice.event.CaseLockedEvent
import io.smileinspector.webhookservice.event.CaseStatusChangedData
import io.smileinspector.webhookservice.event.CaseStatusChangedEvent
import io.smileinspector.webhookservice.event.CaseUnlockedEvent
import io.smileinspector.webhookservice.event.RevisionApprovedData
import io.smileinspector.webhookservice.event.RevisionApprovedEvent
import io.smileinspector.webhookservice.event.RevisionRejectedData
import io.smileinspector.webhookservice.event.RevisionRejectedEvent
import java.time.Instant
import java.util.UUID

private const val TEST_CASE_CODE = "0000000000"
private const val TEST_REVISION_UID = "00000000-0000-0000-0000-000000000000"
private const val TEST_EVENT_VERSION = 1
private val TEST_USER_UID = UUID(0, 0)

fun testEvent(type: WebhookEventType, accountUid: UUID): AccountAwareEvent {
    val eventId = UUID.randomUUID()
    val time = Instant.now().toString()
    val case = CaseData(TEST_CASE_CODE)
    return when (type) {
        WebhookEventType.CASE_CREATED -> CaseCreatedEvent(eventId, accountUid, time, TEST_EVENT_VERSION, case)
        WebhookEventType.CASE_FILES_CHANGED -> CaseFilesChangedEvent(eventId, accountUid, time, TEST_EVENT_VERSION, case)
        WebhookEventType.CASE_STATUS_CHANGED -> CaseStatusChangedEvent(
            eventId, accountUid, time, TEST_EVENT_VERSION, CaseStatusChangedData(TEST_CASE_CODE, "NEW", "IN_PROGRESS"),
        )
        WebhookEventType.CASE_LOCKED -> CaseLockedEvent(
            eventId, accountUid, time, TEST_EVENT_VERSION, CaseLockData(TEST_CASE_CODE, TEST_USER_UID),
        )
        WebhookEventType.CASE_UNLOCKED -> CaseUnlockedEvent(
            eventId, accountUid, time, TEST_EVENT_VERSION, CaseLockData(TEST_CASE_CODE, TEST_USER_UID),
        )
        WebhookEventType.REVISION_APPROVED -> RevisionApprovedEvent(
            eventId, accountUid, time, TEST_EVENT_VERSION,
            RevisionApprovedData(TEST_CASE_CODE, TEST_REVISION_UID, "Test User", TEST_USER_UID),
        )
        WebhookEventType.REVISION_REJECTED -> RevisionRejectedEvent(
            eventId, accountUid, time, TEST_EVENT_VERSION,
            RevisionRejectedData(TEST_CASE_CODE, TEST_REVISION_UID, "Test User", TEST_USER_UID, "Test comment"),
        )
    }
}
