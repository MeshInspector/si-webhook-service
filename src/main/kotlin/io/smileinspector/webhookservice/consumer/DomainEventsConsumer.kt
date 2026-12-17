package io.smileinspector.webhookservice.consumer

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.micronaut.context.annotation.Requires
import io.micronaut.context.env.Environment
import io.micronaut.context.event.ApplicationEventListener
import io.micronaut.context.event.StartupEvent
import io.smileinspector.webhookservice.scope.AppCoroutineScope
import jakarta.inject.Singleton
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.future.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.slf4j.MDCContext
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.withContext
import org.slf4j.MDC
import software.amazon.awssdk.services.sqs.SqsAsyncClient
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityBatchRequest
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityBatchRequestEntry
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest
import software.amazon.awssdk.services.sqs.model.Message
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest
import java.time.Duration
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

private val logger = KotlinLogging.logger {}

private const val MAX_RECEIVE_BATCH = 10
private const val WAIT_TIME_SECONDS = 20
private const val RECEIVE_ERROR_PAUSE_MS = 1000L
private const val KEY_MESSAGE_ID = "sqs.message.id"
private const val KEY_MESSAGE_GROUP_ID = "sqs.message.group.id"
private const val KEY_SERVICE_NAME = "service.name"
private const val KEY_ENVIRONMENT = "environment"

@Singleton
@Requires(notEnv = [Environment.TEST])
@Requires(property = "domain-events.queue-url", pattern = ".+")
class DomainEventsConsumer(
    private val sqsClient: SqsAsyncClient,
    private val processor: DomainEventProcessor,
    private val appScope: AppCoroutineScope,
    @Property(name = "domain-events.queue-url") private val queueUrl: String,
    @Property(name = "domain-events.max-concurrency") maxConcurrency: Int,
    @Property(name = "domain-events.heartbeat-interval") private val heartbeatInterval: Duration,
    @Property(name = "domain-events.visibility-timeout") private val visibilityTimeout: Duration,
    @Property(name = "application.metadata.service-name") private val serviceName: String,
    @Property(name = "application.metadata.environment") private val environment: String,
) : ApplicationEventListener<StartupEvent> {

    private val slots = Semaphore(maxConcurrency)

    override fun onApplicationEvent(event: StartupEvent) {
        logger.info { "Consuming domain events from $queueUrl" }
        appScope.launch { receiveLoop() }
    }

    private suspend fun receiveLoop() {
        while (coroutineContext.isActive) {
            val permits = acquireSlots()
            val messages = try {
                receive(permits)
            } catch (e: CancellationException) {
                releaseSlots(permits)
                throw e
            } catch (e: Exception) {
                logger.error(e) { "Failed to receive domain events from $queueUrl" }
                releaseSlots(permits)
                delay(RECEIVE_ERROR_PAUSE_MS)
                continue
            }
            val groups = messages.groupBy { it.groupId() }.values
            releaseSlots(permits - groups.size)
            groups.forEach { group ->
                appScope.launch {
                    try {
                        handleGroup(group)
                    } finally {
                        slots.release()
                    }
                }
            }
        }
    }

    internal suspend fun handleGroup(messages: List<Message>) = coroutineScope {
        val processed = AtomicInteger(0)
        val heartbeat = launch { keepInvisible(messages, processed) }
        try {
            for (message in messages) {
                if (!handle(message)) break
                processed.incrementAndGet()
            }
        } finally {
            heartbeat.cancel()
        }
    }

    private suspend fun handle(message: Message): Boolean =
        withContext(MDCContext(MDC.getCopyOfContextMap().orEmpty() + mdcOf(message))) {
            try {
                processor.process(message.body())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(e) { "Failed to process message ${message.messageId()}, leaving its group for redelivery" }
                return@withContext false
            }
            try {
                sqsClient.deleteMessage(
                    DeleteMessageRequest.builder()
                        .queueUrl(queueUrl)
                        .receiptHandle(message.receiptHandle())
                        .build()
                ).await()
                true
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.error(e) { "Failed to delete processed message ${message.messageId()}, leaving its group for redelivery" }
                false
            }
        }

    private suspend fun keepInvisible(messages: List<Message>, processed: AtomicInteger) {
        while (true) {
            delay(heartbeatInterval.toMillis())
            val unfinished = messages.drop(processed.get())
            if (unfinished.isEmpty()) return
            try {
                sqsClient.changeMessageVisibilityBatch(
                    ChangeMessageVisibilityBatchRequest.builder()
                        .queueUrl(queueUrl)
                        .entries(unfinished.map { it.visibilityEntry() })
                        .build()
                ).await()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                logger.warn(e) { "Failed to extend visibility of ${unfinished.size} messages of group ${unfinished.first().groupId()}" }
            }
        }
    }

    private fun Message.visibilityEntry() = ChangeMessageVisibilityBatchRequestEntry.builder()
        .id(messageId())
        .receiptHandle(receiptHandle())
        .visibilityTimeout(visibilityTimeout.toSeconds().toInt())
        .build()

    private fun Message.groupId(): String = attributes()[MessageSystemAttributeName.MESSAGE_GROUP_ID] ?: messageId()

    // Same keys as MdcServerFilter sets for requests: alerts filter logs by context.environment
    private fun mdcOf(message: Message) = mapOf(
        KEY_SERVICE_NAME to serviceName,
        KEY_ENVIRONMENT to environment,
        KEY_MESSAGE_ID to message.messageId(),
        KEY_MESSAGE_GROUP_ID to message.groupId(),
    )

    private suspend fun acquireSlots(): Int {
        slots.acquire()
        var permits = 1
        while (permits < MAX_RECEIVE_BATCH && slots.tryAcquire()) permits++
        return permits
    }

    private fun releaseSlots(count: Int) = repeat(count) { slots.release() }

    private suspend fun receive(maxMessages: Int): List<Message> =
        sqsClient.receiveMessage(
            ReceiveMessageRequest.builder()
                .queueUrl(queueUrl)
                .maxNumberOfMessages(maxMessages)
                .waitTimeSeconds(WAIT_TIME_SECONDS)
                .messageSystemAttributeNames(MessageSystemAttributeName.MESSAGE_GROUP_ID)
                .build()
        ).await().messages()
}
