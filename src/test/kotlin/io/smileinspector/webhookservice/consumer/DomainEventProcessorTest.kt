package io.smileinspector.webhookservice.consumer

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.smileinspector.webhookservice.entity.WebhookEventType
import io.smileinspector.webhookservice.event.BaseEvent
import io.smileinspector.webhookservice.event.CaseStatusChangedData
import io.smileinspector.webhookservice.event.CaseStatusChangedEvent
import io.smileinspector.webhookservice.event.DomainEventParser
import io.smileinspector.webhookservice.webhook.WebhookEventHandler
import java.util.UUID

class DomainEventProcessorTest : StringSpec({

    val parser = mockk<DomainEventParser>()
    val webhookEventHandler = mockk<WebhookEventHandler>(relaxed = true)
    val processor = DomainEventProcessor(parser, webhookEventHandler)

    fun eventOf(type: String): BaseEvent = mockk {
        every { eventType } returns type
        every { eventId } returns UUID.randomUUID()
    }

    val event = CaseStatusChangedEvent(
        eventId = UUID.randomUUID(),
        accountUid = UUID.randomUUID(),
        time = "2026-10-07T10:00:00Z",
        version = 1,
        data = CaseStatusChangedData(caseCode = "C-1", fromStatus = "IN_REVIEW", toStatus = "APPROVED"),
    )

    beforeTest { clearAllMocks() }

    "passes every webhook event type to the webhook handler" {
        WebhookEventType.entries.forEach { type ->
            val typed = eventOf(type.detailType)
            every { parser.parse(type.name) } returns typed

            processor.process(type.name)

            coVerify(exactly = 1) { webhookEventHandler.handle(typed) }
        }
    }

    "skips events without a handler" {
        every { parser.parse("body") } returns eventOf("invoice.paid")

        processor.process("body")

        coVerify(exactly = 0) { webhookEventHandler.handle(any()) }
    }

    "skips events the parser does not know" {
        every { parser.parse("body") } returns null

        processor.process("body")

        coVerify(exactly = 0) { webhookEventHandler.handle(any()) }
    }

    "propagates handler failures" {
        every { parser.parse("body") } returns event
        coEvery { webhookEventHandler.handle(any<BaseEvent>()) } throws IllegalStateException("dynamo is down")

        shouldThrow<IllegalStateException> { processor.process("body") }
    }
})
