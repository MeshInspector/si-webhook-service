package io.smileinspector.webhookservice.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.mockk.clearAllMocks
import io.mockk.every
import io.smileinspector.webhookservice.auth.context.UserSecurityContext
import io.smileinspector.webhookservice.config.DynamoDbTestContainer
import io.smileinspector.webhookservice.dto.SaveWebhookConfigurationRequestDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationListResponseDto
import io.smileinspector.webhookservice.dto.WebhookDeliveryListResponseDto
import io.smileinspector.webhookservice.entity.WebhookDelivery
import io.smileinspector.webhookservice.repository.TestWebhookDeliveriesTable
import io.smileinspector.webhookservice.repository.TestWebhookConfigurationsTable
import io.smileinspector.webhookservice.repository.WebhookDeliveriesRepository
import java.util.UUID

@MicronautTest
class AccountWebhookConfigurationsControllerTest(
    @Client("/") private val client: HttpClient,
    private val userSecurityContext: UserSecurityContext,
    private val testTable: TestWebhookConfigurationsTable,
    private val deliveriesTable: TestWebhookDeliveriesTable,
    private val deliveriesRepository: WebhookDeliveriesRepository,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    private val adminUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val adminAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val targetAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000003")

    private val basePath = "/v1/webhook-configurations/admin"

    private fun put(eventType: String, url: String): WebhookConfigurationDto =
        client.toBlocking().retrieve(
            HttpRequest.PUT("$basePath/$eventType?accountUid=$targetAccountUid", SaveWebhookConfigurationRequestDto(url)),
            WebhookConfigurationDto::class.java,
        )

    private fun get(eventType: String): WebhookConfigurationDto =
        client.toBlocking().retrieve(
            HttpRequest.GET<Any>("$basePath/$eventType?accountUid=$targetAccountUid"),
            WebhookConfigurationDto::class.java,
        )

    private fun list(accountUid: UUID): WebhookConfigurationListResponseDto =
        client.toBlocking().retrieve(
            HttpRequest.GET<Any>("$basePath?accountUid=$accountUid"),
            WebhookConfigurationListResponseDto::class.java,
        )

    private fun deliveries(query: String): WebhookDeliveryListResponseDto =
        client.toBlocking().retrieve(
            HttpRequest.GET<Any>("/v1/webhook-configurations/deliveries?accountUid=$targetAccountUid&$query"),
            WebhookDeliveryListResponseDto::class.java,
        )

    private suspend fun saveDelivery(minute: Int, eventType: String, status: String, account: UUID = targetAccountUid) {
        val createdAt = "2026-12-17T10:%02d:00.000Z".format(minute)
        val eventId = UUID.randomUUID().toString()
        deliveriesRepository.save(
            WebhookDelivery(
                accountUid = account.toString(),
                deliveryId = "$createdAt#$eventId",
                eventId = eventId,
                eventType = eventType,
                url = "https://example.com/hook",
                status = status,
                attempts = 1,
                createdAt = createdAt,
            )
        )
    }

    private fun statusOf(block: () -> Unit): HttpStatus =
        shouldThrow<HttpClientResponseException> { block() }.status

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            testTable.recreate()
            deliveriesTable.recreate()
            every { userSecurityContext.getCurrentUserUid() } returns adminUid
            every { userSecurityContext.getAccountUid() } returns adminAccountUid
            every { userSecurityContext.hasRootPermission() } returns true
        }

        "PUT, GET and DELETE work on the account from the query" {
            val created = put("CASE_CREATED", "https://example.com/hook")

            get("CASE_CREATED").token shouldBe created.token
            list(targetAccountUid).items.map { it.eventType } shouldContainExactly listOf("CASE_CREATED")
            list(adminAccountUid).items shouldBe emptyList()

            val response = client.toBlocking().exchange<Any, Any>(
                HttpRequest.DELETE("$basePath/CASE_CREATED?accountUid=$targetAccountUid"),
            )

            response.status shouldBe HttpStatus.NO_CONTENT
            statusOf { get("CASE_CREATED") } shouldBe HttpStatus.NOT_FOUND
        }

        "GET deliveries pages through the account's deliveries newest first" {
            (1..5).forEach { saveDelivery(it, "CASE_CREATED", "DELIVERED") }
            saveDelivery(6, "CASE_CREATED", "DELIVERED", account = adminAccountUid)

            val first = deliveries("limit=2")
            val second = deliveries("limit=2&cursor=${first.nextCursor}")
            val last = deliveries("limit=2&cursor=${second.nextCursor}")

            (first.items + second.items + last.items).map { it.createdAt.substring(14, 16) } shouldContainExactly
                listOf("05", "04", "03", "02", "01")
            last.nextCursor shouldBe null
        }

        "GET deliveries filters by event type and status" {
            saveDelivery(1, "CASE_CREATED", "FAILED")
            saveDelivery(2, "CASE_CREATED", "DELIVERED")
            saveDelivery(3, "CASE_LOCKED", "FAILED")
            saveDelivery(4, "CASE_CREATED", "FAILED")

            val page = deliveries("eventType=CASE_CREATED&status=FAILED&limit=1")

            page.items.map { it.createdAt.substring(14, 16) } shouldContainExactly listOf("04")
            deliveries("eventType=CASE_CREATED&status=FAILED&cursor=${page.nextCursor}")
                .items.map { it.createdAt.substring(14, 16) } shouldContainExactly listOf("01")
        }

        "GET deliveries without accountUid returns the current account" {
            saveDelivery(1, "CASE_CREATED", "DELIVERED")
            saveDelivery(2, "CASE_LOCKED", "FAILED", account = adminAccountUid)

            val page = client.toBlocking().retrieve(
                HttpRequest.GET<Any>("/v1/webhook-configurations/deliveries"),
                WebhookDeliveryListResponseDto::class.java,
            )

            page.items.map { it.eventType } shouldContainExactly listOf("CASE_LOCKED")
        }

        "GET deliveries of another account is forbidden for non root users" {
            every { userSecurityContext.hasRootPermission() } returns false

            statusOf { deliveries("limit=1") } shouldBe HttpStatus.FORBIDDEN
        }

        "GET deliveries rejects unknown filters with 400" {
            statusOf { deliveries("status=UNKNOWN") } shouldBe HttpStatus.BAD_REQUEST
            statusOf { deliveries("eventType=UNKNOWN") } shouldBe HttpStatus.BAD_REQUEST
        }
    }
}
