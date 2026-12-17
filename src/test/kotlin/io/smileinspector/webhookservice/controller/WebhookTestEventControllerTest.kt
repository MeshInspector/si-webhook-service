package io.smileinspector.webhookservice.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.annotation.MockBean
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.smileinspector.webhookservice.auth.context.UserSecurityContext
import io.smileinspector.webhookservice.config.DynamoDbTestContainer
import io.smileinspector.webhookservice.dto.SaveWebhookConfigurationRequestDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationDto
import io.smileinspector.webhookservice.dto.WebhookDeliveryDto
import io.smileinspector.webhookservice.dto.WebhookTestResultDto
import io.smileinspector.webhookservice.entity.WebhookDelivery
import io.smileinspector.webhookservice.entity.WebhookDeliveryStatus
import io.smileinspector.webhookservice.event.AccountAwareEvent
import io.smileinspector.webhookservice.event.RevisionRejectedEvent
import io.smileinspector.webhookservice.repository.TestWebhookConfigurationsTable
import io.smileinspector.webhookservice.repository.TestWebhookDeliveriesTable
import io.smileinspector.webhookservice.repository.WebhookDeliveriesRepository
import io.smileinspector.webhookservice.webhook.DeliveryResult
import io.smileinspector.webhookservice.webhook.WebhookSender
import java.net.URLEncoder
import java.util.UUID

@MicronautTest
class WebhookTestEventControllerTest(
    @Client("/") private val client: HttpClient,
    private val userSecurityContext: UserSecurityContext,
    private val testTable: TestWebhookConfigurationsTable,
    private val sender: WebhookSender,
    private val deliveriesTable: TestWebhookDeliveriesTable,
    private val deliveriesRepository: WebhookDeliveriesRepository,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    @MockBean(WebhookSender::class)
    fun sender(): WebhookSender = mockk()

    private val userUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val otherAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000003")

    private fun save(path: String) {
        client.toBlocking().retrieve(
            HttpRequest.PUT(path, SaveWebhookConfigurationRequestDto("https://example.com/hook")),
            WebhookConfigurationDto::class.java,
        )
    }

    private fun sendTest(path: String): WebhookTestResultDto =
        client.toBlocking().retrieve(HttpRequest.POST(path, ""), WebhookTestResultDto::class.java)

    private val eventId = UUID.fromString("00000000-0000-0000-0000-00000000000a")
    private val failedDeliveryId = "2026-12-17T10:00:00.000Z#$eventId"
    private val payload = "{\"eventId\":\"$eventId\"}"

    private suspend fun saveFailedDelivery(payload: String?) {
        deliveriesRepository.save(
            WebhookDelivery(
                accountUid = otherAccountUid.toString(),
                deliveryId = failedDeliveryId,
                eventId = eventId.toString(),
                eventType = "REVISION_REJECTED",
                url = "https://old.example.com/hook",
                status = "FAILED",
                attempts = 1,
                httpStatus = 401,
                createdAt = "2026-12-17T10:00:00.000Z",
                payload = payload,
            )
        )
    }

    private fun resend(): WebhookDeliveryDto =
        client.toBlocking().retrieve(
            HttpRequest.POST(
                "/v1/webhook-configurations/admin/deliveries/resend?accountUid=$otherAccountUid" +
                    "&deliveryId=${URLEncoder.encode(failedDeliveryId, Charsets.UTF_8)}",
                "",
            ),
            WebhookDeliveryDto::class.java,
        )

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            testTable.recreate()
            deliveriesTable.recreate()
            every { userSecurityContext.getCurrentUserUid() } returns userUid
            every { userSecurityContext.getAccountUid() } returns accountUid
        }

        "POST test sends a sample event of the type to the webhook of the current account" {
            save("/v1/webhook-configurations/REVISION_REJECTED")
            val sent = slot<AccountAwareEvent>()
            coEvery { sender.send(any(), capture(sent), true) } returns
                DeliveryResult(WebhookDeliveryStatus.FAILED, attempts = 1, httpStatus = 401, error = "HTTP 401")

            val result = sendTest("/v1/webhook-configurations/REVISION_REJECTED/test")

            result.status shouldBe "FAILED"
            result.httpStatus shouldBe 401
            result.error shouldBe "HTTP 401"
            sent.captured.shouldBeInstanceOf<RevisionRejectedEvent>()
            sent.captured.accountUid shouldBe accountUid
            coVerify(exactly = 1) { sender.send(match { it.url == "https://example.com/hook" }, any(), true) }
        }

        "POST admin test uses the account from the query" {
            save("/v1/webhook-configurations/admin/CASE_CREATED?accountUid=$otherAccountUid")
            coEvery { sender.send(any(), any(), true) } returns
                DeliveryResult(WebhookDeliveryStatus.DELIVERED, attempts = 1)

            val result = sendTest("/v1/webhook-configurations/admin/CASE_CREATED/test?accountUid=$otherAccountUid")

            result.status shouldBe "DELIVERED"
            coVerify { sender.send(match { it.accountUid == otherAccountUid.toString() }, any(), true) }
        }

        "POST resend sends the saved payload to the current webhook and saves a new delivery" {
            save("/v1/webhook-configurations/admin/REVISION_REJECTED?accountUid=$otherAccountUid")
            saveFailedDelivery(payload)
            coEvery { sender.resend(any(), eventId, payload) } returns
                DeliveryResult(WebhookDeliveryStatus.DELIVERED, attempts = 1, httpStatus = 200, payload = payload)

            val result = resend()

            result.status shouldBe "DELIVERED"
            result.httpStatus shouldBe 200
            result.eventId shouldBe eventId.toString()
            result.url shouldBe "https://example.com/hook"
            result.resendable shouldBe true
            coVerify(exactly = 1) { sender.resend(match { it.url == "https://example.com/hook" }, eventId, payload) }
            deliveriesRepository.find(otherAccountUid, result.deliveryId)?.status shouldBe "DELIVERED"
        }

        "POST resend returns 400 for a delivery without a saved payload" {
            save("/v1/webhook-configurations/admin/REVISION_REJECTED?accountUid=$otherAccountUid")
            saveFailedDelivery(payload = null)

            shouldThrow<HttpClientResponseException> { resend() }.status shouldBe HttpStatus.BAD_REQUEST
            coVerify(exactly = 0) { sender.resend(any(), any(), any()) }
        }

        "POST resend returns 404 for an unknown delivery" {
            shouldThrow<HttpClientResponseException> { resend() }.status shouldBe HttpStatus.NOT_FOUND
        }

        "POST test returns 404 when the account has no webhook for the type" {
            shouldThrow<HttpClientResponseException> {
                sendTest("/v1/webhook-configurations/CASE_LOCKED/test")
            }.status shouldBe HttpStatus.NOT_FOUND
            coVerify(exactly = 0) { sender.send(any(), any(), any()) }
        }
    }
}
