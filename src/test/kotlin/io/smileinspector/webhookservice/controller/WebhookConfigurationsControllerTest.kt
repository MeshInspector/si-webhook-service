package io.smileinspector.webhookservice.controller

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldEndWith
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldNotContain
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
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
import io.smileinspector.webhookservice.dto.WebhookEventTypesResponseDto
import io.smileinspector.webhookservice.repository.TestWebhookConfigurationsTable
import java.util.UUID

@MicronautTest
class WebhookConfigurationsControllerTest(
    @Client("/") private val client: HttpClient,
    private val userSecurityContext: UserSecurityContext,
    private val testTable: TestWebhookConfigurationsTable,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    private val userUid = UUID.fromString("00000000-0000-0000-0000-000000000001")
    private val accountUid = UUID.fromString("00000000-0000-0000-0000-000000000002")
    private val otherAccountUid = UUID.fromString("00000000-0000-0000-0000-000000000003")

    private fun put(eventType: String, url: String): WebhookConfigurationDto =
        client.toBlocking().retrieve(
            HttpRequest.PUT("/v1/webhook-configurations/$eventType", SaveWebhookConfigurationRequestDto(url)),
            WebhookConfigurationDto::class.java,
        )

    private fun get(eventType: String): WebhookConfigurationDto =
        client.toBlocking().retrieve(
            HttpRequest.GET<Any>("/v1/webhook-configurations/$eventType"),
            WebhookConfigurationDto::class.java,
        )

    private fun list(): WebhookConfigurationListResponseDto =
        client.toBlocking().retrieve(
            HttpRequest.GET<Any>("/v1/webhook-configurations"),
            WebhookConfigurationListResponseDto::class.java,
        )

    private fun actAs(account: UUID) {
        every { userSecurityContext.getAccountUid() } returns account
    }

    private fun statusOf(block: () -> Unit): HttpStatus =
        shouldThrow<HttpClientResponseException> { block() }.status

    init {
        beforeTest {
            clearAllMocks(answers = false, recordedCalls = true)
            testTable.recreate()
            every { userSecurityContext.getCurrentUserUid() } returns userUid
            actAs(accountUid)
        }

        "GET /event-types returns all supported event types" {
            val response = client.toBlocking().retrieve(
                HttpRequest.GET<Any>("/v1/webhook-configurations/event-types"),
                WebhookEventTypesResponseDto::class.java,
            )

            response.items shouldContainExactly listOf(
                "CASE_CREATED", "CASE_FILES_CHANGED", "REVISION_REJECTED", "REVISION_APPROVED", "CASE_STATUS_CHANGED",
                "CASE_LOCKED", "CASE_UNLOCKED",
            )
        }

        "PUT creates a configuration with a whk- token" {
            val created = put("CASE_CREATED", "https://example.com/hook")

            created.eventType shouldBe "CASE_CREATED"
            created.url shouldBe "https://example.com/hook"
            created.token shouldMatch Regex("whk-[0-9A-F]{32}")
            created.maskedToken shouldEndWith created.token.takeLast(4)
            created.maskedToken shouldNotContain created.token.substring(4, 32)
            created.createdAt shouldNotBe ""
        }

        "PUT on existing event type replaces url, rotates token and keeps createdAt" {
            val first = put("CASE_FILES_CHANGED", "https://example.com/one")
            val second = put("CASE_FILES_CHANGED", "https://example.com/two")

            second.url shouldBe "https://example.com/two"
            second.token shouldNotBe first.token
            second.createdAt shouldBe first.createdAt
            get("CASE_FILES_CHANGED").token shouldBe second.token
            list().items.map { it.eventType } shouldContainExactly listOf("CASE_FILES_CHANGED")
        }

        "GET list returns masked tokens of the current account only" {
            val created = put("CASE_CREATED", "https://example.com/a")
            put("REVISION_APPROVED", "https://example.com/b")
            actAs(otherAccountUid)
            put("CASE_FILES_CHANGED", "https://other.com/c")
            actAs(accountUid)

            val items = list().items

            items.map { it.eventType } shouldContainExactlyInAnyOrder listOf("CASE_CREATED", "REVISION_APPROVED")
            items.first { it.eventType == "CASE_CREATED" }.maskedToken shouldBe created.maskedToken
        }

        "GET one returns full token and 404 when missing or owned by another account" {
            val created = put("CASE_CREATED", "https://example.com/a")

            get("CASE_CREATED").token shouldBe created.token
            statusOf { get("CASE_FILES_CHANGED") } shouldBe HttpStatus.NOT_FOUND

            actAs(otherAccountUid)
            statusOf { get("CASE_CREATED") } shouldBe HttpStatus.NOT_FOUND
        }

        "DELETE removes configuration and returns 404 afterwards" {
            put("CASE_STATUS_CHANGED", "https://example.com/a")

            val response = client.toBlocking().exchange<Any, Any>(
                HttpRequest.DELETE("/v1/webhook-configurations/CASE_STATUS_CHANGED"),
            )

            response.status shouldBe HttpStatus.NO_CONTENT
            statusOf { get("CASE_STATUS_CHANGED") } shouldBe HttpStatus.NOT_FOUND
            statusOf {
                client.toBlocking().exchange<Any, Any>(
                    HttpRequest.DELETE("/v1/webhook-configurations/CASE_STATUS_CHANGED"),
                )
            } shouldBe HttpStatus.NOT_FOUND
        }

        "DELETE ignores non-json Content-Type" {
            put("CASE_CREATED", "https://example.com/a")

            val response = client.toBlocking().exchange<Any, Any>(
                HttpRequest.DELETE<Any>("/v1/webhook-configurations/CASE_CREATED")
                    .contentType(MediaType.TEXT_PLAIN_TYPE),
            )

            response.status shouldBe HttpStatus.NO_CONTENT
        }

        "PUT rejects invalid urls with 400" {
            listOf(
                "http://example.com/hook",
                "https://",
                "not a url",
                "javascript:alert(1)",
                "",
                "https://example.com/" + "a".repeat(2030),
            ).forEach { url ->
                statusOf { put("CASE_CREATED", url) } shouldBe HttpStatus.BAD_REQUEST
            }
            list().items shouldBe emptyList()
        }

        "PUT rejects internal and own hosts with 400" {
            listOf(
                "https://api.smileinspector.io/hook",
                "https://api.dev.example.com/hook",
                "https://localhost/hook",
                "https://169.254.169.254/latest/meta-data",
                "https://user:pass@example.com/hook",
                "https://example.com:8080/hook",
            ).forEach { url ->
                statusOf { put("CASE_CREATED", url) } shouldBe HttpStatus.BAD_REQUEST
            }
            list().items shouldBe emptyList()
        }

        "unknown or lower-case event type returns 400" {
            statusOf { put("UNKNOWN", "https://example.com") } shouldBe HttpStatus.BAD_REQUEST
            statusOf { put("case_created", "https://example.com") } shouldBe HttpStatus.BAD_REQUEST
            statusOf { get("UNKNOWN") } shouldBe HttpStatus.BAD_REQUEST
        }
    }
}
