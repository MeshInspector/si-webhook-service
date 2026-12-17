package io.smileinspector.webhookservice.webhook

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.http.client.exceptions.ContentLengthExceededException
import io.micronaut.http.client.exceptions.HttpClientException
import io.micronaut.http.client.exceptions.HttpClientResponseException
import io.smileinspector.webhookservice.dto.WebhookPayloadDto
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookDeliveryStatus
import io.micronaut.json.JsonMapper
import io.smileinspector.webhookservice.event.AccountAwareEvent
import jakarta.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.reactive.awaitSingle
import kotlinx.coroutines.withTimeoutOrNull
import java.net.URI
import java.net.URISyntaxException
import java.util.UUID

private val logger = KotlinLogging.logger {}

const val WEBHOOK_EVENT_ID_HEADER = "X-Webhook-Event-Id"
const val WEBHOOK_TEST_HEADER = "X-Webhook-Test"
private val RETRY_DELAYS_MS = listOf(100L, 200L, 500L)
private const val ATTEMPT_TIMEOUT_MS = 5000L

@Singleton
open class WebhookSender(
    @Client(id = "webhooks") private val httpClient: HttpClient,
    private val urlValidator: WebhookUrlValidator,
    private val jsonMapper: JsonMapper,
) {

    open suspend fun send(configuration: WebhookConfiguration, event: AccountAwareEvent, test: Boolean = false): DeliveryResult =
        sendPayload(configuration, event.eventId, jsonMapper.writeValueAsString(payloadOf(configuration, event)), test)

    open suspend fun resend(configuration: WebhookConfiguration, eventId: UUID, payload: String): DeliveryResult =
        sendPayload(configuration, eventId, payload, test = false)

    private suspend fun sendPayload(
        configuration: WebhookConfiguration,
        eventId: UUID,
        payload: String,
        test: Boolean,
    ): DeliveryResult {
        val host = hostOf(configuration.url)
        try {
            urlValidator.validate(configuration.url)
        } catch (e: IllegalArgumentException) {
            logger.error { "Webhook ${configuration.eventType} for account ${configuration.accountUid} to $host rejected: ${e.message}" }
            return DeliveryResult(WebhookDeliveryStatus.REJECTED, attempts = 0, error = e.message, payload = payload)
        }

        var attempt = 0
        while (true) {
            val failure = deliver(configuration, eventId, payload, test)
            if (failure.reason == null) {
                return DeliveryResult(WebhookDeliveryStatus.DELIVERED, attempt + 1, failure.httpStatus, payload = payload)
            }
            if (test || !failure.retryable || attempt == RETRY_DELAYS_MS.size) {
                logger.error { "Webhook ${configuration.eventType} delivery to $host failed after ${attempt + 1} attempts: ${failure.reason}" }
                return DeliveryResult(WebhookDeliveryStatus.FAILED, attempt + 1, failure.httpStatus, failure.reason, payload)
            }
            logger.warn { "Webhook ${configuration.eventType} delivery attempt ${attempt + 1} failed: ${failure.reason}" }
            delay(RETRY_DELAYS_MS[attempt++])
        }
    }

    private suspend fun deliver(
        configuration: WebhookConfiguration,
        eventId: UUID,
        payload: String,
        test: Boolean,
    ): AttemptResult =
        try {
            val request = HttpRequest.POST(configuration.url, payload)
                .contentType(MediaType.APPLICATION_JSON_TYPE)
                .bearerAuth(configuration.token)
                .header(WEBHOOK_EVENT_ID_HEADER, eventId.toString())
                .apply { if (test) header(WEBHOOK_TEST_HEADER, "true") }
            val response = withTimeoutOrNull(ATTEMPT_TIMEOUT_MS) { httpClient.exchange(request).awaitSingle() }
            when {
                response == null -> AttemptResult("timed out after $ATTEMPT_TIMEOUT_MS ms", retryable = true)
                response.status.code in 200..299 -> AttemptResult(httpStatus = response.status.code)
                else -> AttemptResult("HTTP ${response.status.code}", retryable = false, response.status.code)
            }
        } catch (e: HttpClientResponseException) {
            AttemptResult("HTTP ${e.status.code}", retryable = e.status.isRetryable(), e.status.code)
        } catch (e: ContentLengthExceededException) {
            AttemptResult(e.message ?: e::class.simpleName.orEmpty(), retryable = false)
        } catch (e: HttpClientException) {
            AttemptResult(e.message ?: e::class.simpleName.orEmpty(), retryable = true)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AttemptResult(e.message ?: e::class.simpleName.orEmpty(), retryable = false)
        }

    private fun hostOf(url: String): String =
        try {
            URI(url).host
        } catch (_: URISyntaxException) {
            null
        } ?: "invalid host"

    private fun HttpStatus.isRetryable(): Boolean = code >= 500 || this == HttpStatus.TOO_MANY_REQUESTS

    private fun payloadOf(configuration: WebhookConfiguration, event: AccountAwareEvent) = WebhookPayloadDto(
        eventId = event.eventId,
        eventType = configuration.eventType,
        accountUid = event.accountUid,
        time = event.time,
        version = event.version,
        data = event.data,
    )

    private data class AttemptResult(val reason: String? = null, val retryable: Boolean = false, val httpStatus: Int? = null)
}

data class DeliveryResult(
    val status: WebhookDeliveryStatus,
    val attempts: Int,
    val httpStatus: Int? = null,
    val error: String? = null,
    val payload: String? = null,
)
