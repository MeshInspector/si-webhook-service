package io.smileinspector.webhookservice.webhook

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookDelivery
import io.smileinspector.webhookservice.entity.WebhookDeliveryStatus
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.event.BaseEvent
import io.smileinspector.webhookservice.event.RevisionApprovedEvent
import io.smileinspector.webhookservice.event.RevisionApprovedData
import io.smileinspector.webhookservice.repository.WebhookConfigurationsRepository
import io.smileinspector.webhookservice.repository.WebhookDeliveriesRepository
import java.time.Duration
import java.time.Instant
import java.util.UUID

class WebhookEventHandlerTest : StringSpec({

    val repository = mockk<WebhookConfigurationsRepository>()
    val deliveriesRepository = mockk<WebhookDeliveriesRepository>(relaxed = true)
    val sender = mockk<WebhookSender>()
    val handler = WebhookEventHandler(repository, deliveriesRepository, sender, Duration.ofDays(30))
    val delivered = DeliveryResult(WebhookDeliveryStatus.DELIVERED, attempts = 1)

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
        coVerify(exactly = 0) { deliveriesRepository.save(any()) }
    }

    "sends the event to the configured webhook" {
        coEvery { repository.find(accountUid, WebhookEventType.REVISION_APPROVED) } returns configuration
        coEvery { sender.send(configuration, event) } returns delivered

        handler.handle(event)

        coVerify(exactly = 1) { sender.send(configuration, event) }
    }

    "records the delivery result" {
        val saved = slot<WebhookDelivery>()
        coEvery { repository.find(accountUid, WebhookEventType.REVISION_APPROVED) } returns configuration
        coEvery { sender.send(configuration, event) } returns
            DeliveryResult(WebhookDeliveryStatus.FAILED, attempts = 4, httpStatus = 503, error = "HTTP 503", payload = "{}")
        coEvery { deliveriesRepository.save(capture(saved)) } returns Unit

        handler.handle(event)

        saved.captured.accountUid shouldBe accountUid.toString()
        with(saved.captured) {
            deliveryId shouldBe "$createdAt#${event.eventId}"
            createdAt shouldMatch Regex("""\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{3}Z""")
            eventId shouldBe event.eventId.toString()
            eventType shouldBe "REVISION_APPROVED"
            url shouldBe configuration.url
            status shouldBe "FAILED"
            attempts shouldBe 4
            httpStatus shouldBe 503
            error shouldBe "HTTP 503"
            payload shouldBe "{}"
            expiresAt shouldBe Instant.parse(createdAt).plus(Duration.ofDays(30)).epochSecond
        }
    }

    "does not fail the event when recording the delivery fails" {
        coEvery { repository.find(accountUid, WebhookEventType.REVISION_APPROVED) } returns configuration
        coEvery { sender.send(configuration, event) } returns delivered
        coEvery { deliveriesRepository.save(any()) } throws IllegalStateException("dynamo is down")

        handler.handle(event)
    }

    "swallows a failed delivery" {
        coEvery { repository.find(accountUid, WebhookEventType.REVISION_APPROVED) } returns configuration
        coEvery { sender.send(configuration, event) } returns
            DeliveryResult(WebhookDeliveryStatus.FAILED, attempts = 1, httpStatus = 400, error = "HTTP 400")

        handler.handle(event)
    }

    "propagates repository failures" {
        coEvery { repository.find(any(), any()) } throws IllegalStateException("dynamo is down")

        shouldThrow<IllegalStateException> { handler.handle(event) }
    }
})
