package io.smileinspector.webhookservice.event

import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import java.util.UUID

@MicronautTest
class DomainEventParserTest(
    private val parser: DomainEventParser,
) : StringSpec({

    val eventId = UUID.fromString("00000000-0000-0000-0000-00000000000a")
    val accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    val revisionUid = "legacy-non-uuid-revision"
    val userUid = UUID.fromString("00000000-0000-0000-0000-000000000003")

    fun envelope(detailType: String, detail: String) = """
        {
          "version": "0",
          "id": "${UUID.randomUUID()}",
          "detail-type": "$detailType",
          "source": "case-management-service",
          "account": "123456789012",
          "time": "2026-10-07T10:00:00Z",
          "region": "us-east-1",
          "resources": [],
          "detail": $detail
        }
    """.trimIndent()

    fun detail(data: String, accountUidField: String = """"accountUid": "$accountUid",""") = """
        {
          "eventId": "$eventId",
          $accountUidField
          "version": 1,
          "data": $data
        }
    """.trimIndent()

    val caseData = """{ "caseCode": "C-1" }"""
    val revisionData = """{ "caseCode": "C-1", "revisionUid": "$revisionUid" }"""

    "parses case.created" {
        val event = parser.parse(envelope(DomainEventTypes.CASE_CREATED, detail(caseData)))

        val created = event.shouldBeInstanceOf<CaseCreatedEvent>()
        created.eventType shouldBe DomainEventTypes.CASE_CREATED
        created.eventId shouldBe eventId
        created.accountUid shouldBe accountUid
        created.time shouldBe "2026-10-07T10:00:00Z"
        created.version shouldBe 1
        created.data shouldBe CaseData(caseCode = "C-1")
    }

    "parses case.files.changed" {
        val event = parser.parse(envelope(DomainEventTypes.CASE_FILES_CHANGED, detail(caseData)))

        event.shouldBeInstanceOf<CaseFilesChangedEvent>().data shouldBe CaseData(caseCode = "C-1")
    }

    "parses case.status.changed" {
        val data = """{ "caseCode": "C-1", "fromStatus": "IN_REVIEW", "toStatus": "APPROVED" }"""

        val event = parser.parse(envelope(DomainEventTypes.CASE_STATUS_CHANGED, detail(data)))

        event.shouldBeInstanceOf<CaseStatusChangedEvent>().data shouldBe
            CaseStatusChangedData(caseCode = "C-1", fromStatus = "IN_REVIEW", toStatus = "APPROVED")
    }

    "parses case.status.changed without a previous status" {
        val data = """{ "caseCode": "C-1", "fromStatus": null, "toStatus": "APPROVED" }"""

        val event = parser.parse(envelope(DomainEventTypes.CASE_STATUS_CHANGED, detail(data)))

        event.shouldBeInstanceOf<CaseStatusChangedEvent>().data shouldBe
            CaseStatusChangedData(caseCode = "C-1", fromStatus = null, toStatus = "APPROVED")
    }

    "parses case.locked" {
        val data = """{ "caseCode": "C-1", "userUid": "$userUid" }"""

        val event = parser.parse(envelope(DomainEventTypes.CASE_LOCKED, detail(data)))

        val locked = event.shouldBeInstanceOf<CaseLockedEvent>()
        locked.eventType shouldBe DomainEventTypes.CASE_LOCKED
        locked.data shouldBe CaseLockData(caseCode = "C-1", userUid = userUid)
    }

    "parses case.unlocked" {
        val data = """{ "caseCode": "C-1", "userUid": "$userUid" }"""

        val event = parser.parse(envelope(DomainEventTypes.CASE_UNLOCKED, detail(data)))

        val unlocked = event.shouldBeInstanceOf<CaseUnlockedEvent>()
        unlocked.eventType shouldBe DomainEventTypes.CASE_UNLOCKED
        unlocked.data shouldBe CaseLockData(caseCode = "C-1", userUid = userUid)
    }

    "fails when case.locked misses userUid" {
        shouldThrowAny {
            parser.parse(envelope(DomainEventTypes.CASE_LOCKED, detail(caseData)))
        }
    }

    "parses revision.approved" {
        val data = """{ "caseCode": "C-1", "revisionUid": "$revisionUid", "initiatedBy": "Jane Doe", "initiatedByUid": "$userUid" }"""
        val event = parser.parse(envelope(DomainEventTypes.REVISION_APPROVED, detail(data)))

        event.shouldBeInstanceOf<RevisionApprovedEvent>().data shouldBe
            RevisionApprovedData(caseCode = "C-1", revisionUid = revisionUid, initiatedBy = "Jane Doe", initiatedByUid = userUid)
    }

    "parses revision.rejected" {
        val data = """{ "caseCode": "C-1", "revisionUid": "$revisionUid", "initiatedBy": "Jane Doe", "initiatedByUid": "$userUid", "comment": "Fix the bite" }"""
        val event = parser.parse(envelope(DomainEventTypes.REVISION_REJECTED, detail(data)))

        event.shouldBeInstanceOf<RevisionRejectedEvent>().data shouldBe
            RevisionRejectedData(
                caseCode = "C-1",
                revisionUid = revisionUid,
                initiatedBy = "Jane Doe",
                initiatedByUid = userUid,
                comment = "Fix the bite",
            )
    }

    "parses revision events published before the initiator and comment were added" {
        parser.parse(envelope(DomainEventTypes.REVISION_APPROVED, detail(revisionData)))
            .shouldBeInstanceOf<RevisionApprovedEvent>().data shouldBe
            RevisionApprovedData(caseCode = "C-1", revisionUid = revisionUid)
        parser.parse(envelope(DomainEventTypes.REVISION_REJECTED, detail(revisionData)))
            .shouldBeInstanceOf<RevisionRejectedEvent>().data shouldBe
            RevisionRejectedData(caseCode = "C-1", revisionUid = revisionUid)
    }

    "returns null for an unknown detail-type without reading its detail" {
        parser.parse(envelope("invoice.paid", """{ "anything": ["else"] }""")).shouldBeNull()
    }

    "skips a known event without accountUid" {
        parser.parse(envelope(DomainEventTypes.REVISION_APPROVED, detail(revisionData, accountUidField = ""))).shouldBeNull()
    }

    "fails when a known event misses eventId" {
        shouldThrowAny {
            parser.parse(envelope(DomainEventTypes.REVISION_APPROVED, """{ "accountUid": "$accountUid", "version": 1, "data": $revisionData }"""))
        }
    }

    "fails when event data misses a required field" {
        shouldThrowAny {
            parser.parse(envelope(DomainEventTypes.REVISION_APPROVED, detail("""{ "caseCode": "C-1" }""")))
        }
    }

    "fails on invalid json" {
        shouldThrowAny { parser.parse("not a json") }
    }
})
