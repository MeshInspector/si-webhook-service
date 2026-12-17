package io.smileinspector.webhookservice.webhook

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.json.JsonMapper
import io.micronaut.json.tree.JsonNode
import io.micronaut.runtime.server.EmbeddedServer
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.clearMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookDeliveryStatus
import io.smileinspector.webhookservice.event.CaseStatusChangedData
import io.smileinspector.webhookservice.event.CaseStatusChangedEvent
import io.smileinspector.webhookservice.event.RevisionRejectedData
import io.smileinspector.webhookservice.event.RevisionRejectedEvent
import java.util.UUID

@MicronautTest
class WebhookSenderTest(
    @Client(id = "webhooks") httpClient: HttpClient,
    private val receiver: TestWebhookReceiverController,
    private val server: EmbeddedServer,
    private val jsonMapper: JsonMapper,
) : StringSpec() {

    private val urlValidator = mockk<WebhookUrlValidator>(relaxed = true)
    private val sender = WebhookSender(httpClient, urlValidator, jsonMapper)

    private val accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")

    private val event = CaseStatusChangedEvent(
        eventId = UUID.fromString("00000000-0000-0000-0000-00000000000a"),
        accountUid = accountUid,
        time = "2026-10-07T10:00:00Z",
        version = 1,
        data = CaseStatusChangedData(caseCode = "C-1", fromStatus = "IN_REVIEW", toStatus = "APPROVED"),
    )

    private fun configuration() = WebhookConfiguration(
        accountUid = accountUid.toString(),
        eventType = "CASE_STATUS_CHANGED",
        url = "${server.url}/test-webhook",
        token = "whk-TOKEN",
    )

    init {
        beforeTest {
            receiver.reset()
            clearMocks(urlValidator)
        }

        "posts the event with the webhook token and event id" {
            val result = sender.send(configuration(), event)
            result.status shouldBe WebhookDeliveryStatus.DELIVERED
            result.httpStatus shouldBe 200

            val webhook = receiver.received.single()
            webhook.authorization shouldBe "Bearer whk-TOKEN"
            webhook.eventId shouldBe "00000000-0000-0000-0000-00000000000a"
            val body = jsonMapper.readValue(webhook.body, JsonNode::class.java)
            body.get("eventId")?.stringValue shouldBe "00000000-0000-0000-0000-00000000000a"
            body.get("eventType")?.stringValue shouldBe "CASE_STATUS_CHANGED"
            body.get("accountUid")?.stringValue shouldBe accountUid.toString()
            body.get("time")?.stringValue shouldBe "2026-10-07T10:00:00Z"
            body.get("version")?.intValue shouldBe 1
            body.get("data")?.get("caseCode")?.stringValue shouldBe "C-1"
            body.get("data")?.get("fromStatus")?.stringValue shouldBe "IN_REVIEW"
            body.get("data")?.get("toStatus")?.stringValue shouldBe "APPROVED"
        }

        "posts the revision rejection initiator and comment" {
            val rejected = RevisionRejectedEvent(
                eventId = UUID.randomUUID(),
                accountUid = accountUid,
                time = "2026-10-07T10:00:00Z",
                version = 1,
                data = RevisionRejectedData(
                    caseCode = "C-1",
                    revisionUid = "rev-1",
                    initiatedBy = "Jane Doe",
                    initiatedByUid = UUID.fromString("00000000-0000-0000-0000-000000000003"),
                    comment = "Fix the bite",
                ),
            )

            sender.send(configuration().copy(eventType = "REVISION_REJECTED"), rejected).status shouldBe WebhookDeliveryStatus.DELIVERED

            val data = jsonMapper.readValue(receiver.received.single().body, JsonNode::class.java).get("data")
            data?.get("revisionUid")?.stringValue shouldBe "rev-1"
            data?.get("initiatedBy")?.stringValue shouldBe "Jane Doe"
            data?.get("initiatedByUid")?.stringValue shouldBe "00000000-0000-0000-0000-000000000003"
            data?.get("comment")?.stringValue shouldBe "Fix the bite"
        }

        "resends a saved payload as is" {
            val payload = sender.send(configuration(), event).payload!!

            sender.resend(configuration(), event.eventId, payload).status shouldBe WebhookDeliveryStatus.DELIVERED

            receiver.received shouldHaveSize 2
            receiver.received.last().body shouldBe payload
            receiver.received.last().eventId shouldBe "00000000-0000-0000-0000-00000000000a"
        }

        "sends a test event once with the test header" {
            receiver.respondWith(HttpStatus.INTERNAL_SERVER_ERROR)

            val result = sender.send(configuration(), event, test = true)

            result.status shouldBe WebhookDeliveryStatus.FAILED
            result.attempts shouldBe 1
            result.httpStatus shouldBe 500
            receiver.received shouldHaveSize 1
            receiver.received.first().test shouldBe "true"
        }

        "does not mark regular events as test" {
            sender.send(configuration(), event)

            receiver.received.first().test shouldBe null
        }

        "retries server errors until the endpoint succeeds" {
            receiver.respondWith(HttpStatus.INTERNAL_SERVER_ERROR, HttpStatus.SERVICE_UNAVAILABLE)

            sender.send(configuration(), event).status shouldBe WebhookDeliveryStatus.DELIVERED

            receiver.received shouldHaveSize 3
        }

        "gives up after three retries" {
            receiver.respondWith(*Array(10) { HttpStatus.INTERNAL_SERVER_ERROR })

            val result = sender.send(configuration(), event)

            result.status shouldBe WebhookDeliveryStatus.FAILED
            result.attempts shouldBe 4
            result.httpStatus shouldBe 500
            receiver.received shouldHaveSize 4
        }

        "retries too many requests" {
            receiver.respondWith(HttpStatus.TOO_MANY_REQUESTS)

            sender.send(configuration(), event).status shouldBe WebhookDeliveryStatus.DELIVERED

            receiver.received shouldHaveSize 2
        }

        "does not retry client errors" {
            receiver.respondWith(HttpStatus.BAD_REQUEST)

            sender.send(configuration(), event).copy(payload = null) shouldBe
                DeliveryResult(WebhookDeliveryStatus.FAILED, attempts = 1, httpStatus = 400, error = "HTTP 400")

            receiver.received shouldHaveSize 1
        }

        "treats an unusable url as a failed delivery" {
            sender.send(configuration().copy(url = "https://exa mple.com/hook"), event).status shouldBe WebhookDeliveryStatus.FAILED

            receiver.received shouldHaveSize 0
        }

        "validates the url before sending and skips rejected urls" {
            coEvery { urlValidator.validate(any()) } throws IllegalArgumentException("URL host is not allowed")

            sender.send(configuration(), event).copy(payload = null) shouldBe
                DeliveryResult(WebhookDeliveryStatus.REJECTED, attempts = 0, error = "URL host is not allowed")

            coVerify { urlValidator.validate(configuration().url) }
            receiver.received shouldHaveSize 0
        }

        "does not retry responses larger than the allowed content length" {
            receiver.responseBody = "a".repeat(100 * 1024)

            sender.send(configuration(), event).status shouldBe WebhookDeliveryStatus.FAILED

            receiver.received shouldHaveSize 1
        }

        "treats redirects as a failed delivery" {
            receiver.respondWith(HttpStatus.FOUND)

            sender.send(configuration(), event).status shouldBe WebhookDeliveryStatus.FAILED

            receiver.received shouldHaveSize 1
        }
    }
}
