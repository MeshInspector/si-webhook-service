package io.smileinspector.webhookservice.webhook

import io.micronaut.context.annotation.Requires
import io.micronaut.http.HttpHeaders
import io.micronaut.http.HttpRequest
import io.micronaut.http.HttpResponse
import io.micronaut.http.HttpStatus
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Post
import java.util.concurrent.ConcurrentLinkedQueue

data class ReceivedWebhook(val authorization: String?, val eventId: String?, val body: String, val test: String? = null)

@Requires(env = ["test"])
@Controller("/test-webhook")
class TestWebhookReceiverController {

    val received = ConcurrentLinkedQueue<ReceivedWebhook>()
    private val responses = ConcurrentLinkedQueue<HttpStatus>()
    @Volatile
    var responseBody: String? = null

    fun respondWith(vararg statuses: HttpStatus) {
        responses.addAll(statuses)
    }

    fun reset() {
        received.clear()
        responses.clear()
        responseBody = null
    }

    @Post
    fun receive(request: HttpRequest<*>, @Body body: String): HttpResponse<*> {
        received.add(
            ReceivedWebhook(
                authorization = request.headers[HttpHeaders.AUTHORIZATION],
                eventId = request.headers[WEBHOOK_EVENT_ID_HEADER],
                body = body,
                test = request.headers[WEBHOOK_TEST_HEADER],
            )
        )
        val response = HttpResponse.status<Any>(responses.poll() ?: HttpStatus.OK)
        return responseBody?.let { response.body(it) } ?: response
    }
}
