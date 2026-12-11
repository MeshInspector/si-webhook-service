package io.smileinspector.webhookservice.webhook

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.event.BaseEvent
import io.smileinspector.webhookservice.event.RevisionApprovedEvent
import io.smileinspector.webhookservice.event.RevisionApprovedData
import io.smileinspector.webhookservice.repository.WebhookConfigurationsRepository
import java.util.UUID

class WebhookEventHandlerTest : StringSpec({

    val repository = mockk<WebhookConfigurationsRepository>()
    val sender = mockk<WebhookSender>()
    val handler = WebhookEventHandler(repository, sender)

    val accountUid = UUID.randomUUID()
    val event = RevisionApprovedEvent(
        eventId = UUID.randomUUID(),
        accountUid = accountUid,
        time = "2026-10-07T10:00:00Z",
        version = 1,
        data = RevisionApprovedData(caseCode = "C-1", revisionUid = "rev-1", initiatedBy = "Jane Doe"),
    )
    val configuration = WebhookConfiguration(
        accountUid = accountUid.toString(),
        eventType = WebhookEventType.REVISION_APPROVED.name,
        url = "https://example.com/hook",
        token = "whk-TOKEN",
    )

    beforeTest { clearAllMocks() }

    "skips a webhook event type without account" {
        val withoutAccount = mockk<BaseEvent> {
            every { eventType } returns WebhookEventType.REVISION_APPROVED.detailType
            every { eventId } returns UUID.randomUUID()
        }

        handler.handle(withoutAccount)

        coVerify(exactly = 0) { repository.find(any(), any()) }
        coVerify(exactly = 0) { sender.send(any(), any()) }
    }

    "does nothing when the account has no webhook for the event type" {
        coEvery { repository.find(accountUid, WebhookEventType.REVISION_APPROVED) } returns null

        handler.handle(event)

        coVerify(exactly = 0) { sender.send(any(), any()) }
    }

    "sends the event to the configured webhook" {
        coEvery { repository.find(accountUid, WebhookEventType.REVISION_APPROVED) } returns configuration
        coEvery { sender.send(configuration, event) } returns true

        handler.handle(event)

        coVerify(exactly = 1) { sender.send(configuration, event) }
    }

    "swallows a failed delivery" {
        coEvery { repository.find(accountUid, WebhookEventType.REVISION_APPROVED) } returns configuration
        coEvery { sender.send(configuration, event) } returns false

        handler.handle(event)
    }

    "propagates repository failures" {
        coEvery { repository.find(any(), any()) } throws IllegalStateException("dynamo is down")

        shouldThrow<IllegalStateException> { handler.handle(event) }
    }
})
