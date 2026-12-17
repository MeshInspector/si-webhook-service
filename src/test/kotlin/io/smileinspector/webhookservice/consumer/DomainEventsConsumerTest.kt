package io.smileinspector.webhookservice.consumer

import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.micronaut.context.event.StartupEvent
import io.mockk.clearAllMocks
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.smileinspector.webhookservice.scope.AppCoroutineScope
import kotlinx.coroutines.delay
import software.amazon.awssdk.services.sqs.SqsAsyncClient
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityBatchRequest
import software.amazon.awssdk.services.sqs.model.ChangeMessageVisibilityBatchResponse
import software.amazon.awssdk.services.sqs.model.DeleteMessageRequest
import software.amazon.awssdk.services.sqs.model.DeleteMessageResponse
import software.amazon.awssdk.services.sqs.model.Message
import software.amazon.awssdk.services.sqs.model.MessageSystemAttributeName
import software.amazon.awssdk.services.sqs.model.ReceiveMessageRequest
import software.amazon.awssdk.services.sqs.model.ReceiveMessageResponse
import java.time.Duration
import java.util.Collections
import java.util.concurrent.CompletableFuture
import kotlin.time.Duration.Companion.seconds

private const val QUEUE_URL = "https://sqs.us-east-1.amazonaws.com/123456789012/domain-events-webhook-service.fifo"

class DomainEventsConsumerTest : StringSpec({

    val sqsClient = mockk<SqsAsyncClient>()
    val processor = mockk<DomainEventProcessor>()

    fun message(id: String, group: String = "account-1") = Message.builder()
        .messageId(id)
        .receiptHandle("rh-$id")
        .body(id)
        .attributes(mapOf(MessageSystemAttributeName.MESSAGE_GROUP_ID to group))
        .build()

    fun consumer(
        scope: AppCoroutineScope = AppCoroutineScope(),
        maxConcurrency: Int = 50,
        heartbeatInterval: Duration = Duration.ofSeconds(20),
    ) = DomainEventsConsumer(
        sqsClient, processor, scope, QUEUE_URL, maxConcurrency, heartbeatInterval, Duration.ofSeconds(60),
        "webhook-api", "test",
    )

    fun deletedReceiptHandles(): List<String> {
        val requests = mutableListOf<DeleteMessageRequest>()
        verify(atLeast = 0) { sqsClient.deleteMessage(capture(requests)) }
        return requests.map { it.receiptHandle() }
    }

    beforeTest {
        clearAllMocks()
        every { sqsClient.deleteMessage(any<DeleteMessageRequest>()) } returns
            CompletableFuture.completedFuture(DeleteMessageResponse.builder().build())
        every { sqsClient.changeMessageVisibilityBatch(any<ChangeMessageVisibilityBatchRequest>()) } returns
            CompletableFuture.completedFuture(ChangeMessageVisibilityBatchResponse.builder().build())
    }

    "processes a group in order and deletes every message" {
        val processed = Collections.synchronizedList(mutableListOf<String>())
        coEvery { processor.process(any()) } coAnswers { processed.add(firstArg()) }

        consumer().handleGroup(listOf(message("m1"), message("m2"), message("m3")))

        processed shouldContainExactly listOf("m1", "m2", "m3")
        deletedReceiptHandles() shouldContainExactly listOf("rh-m1", "rh-m2", "rh-m3")
    }

    "stops the group at a failed message and keeps the rest for redelivery" {
        coEvery { processor.process("m1") } returns Unit
        coEvery { processor.process("m2") } throws IllegalStateException("dynamo is down")

        consumer().handleGroup(listOf(message("m1"), message("m2"), message("m3")))

        coVerify(exactly = 0) { processor.process("m3") }
        deletedReceiptHandles() shouldContainExactly listOf("rh-m1")
    }

    "keeps unfinished messages of a slow group invisible" {
        coEvery { processor.process("m1") } coAnswers { delay(300) }
        coEvery { processor.process("m2") } returns Unit
        val requests = Collections.synchronizedList(mutableListOf<ChangeMessageVisibilityBatchRequest>())
        every { sqsClient.changeMessageVisibilityBatch(capture(requests)) } returns
            CompletableFuture.completedFuture(ChangeMessageVisibilityBatchResponse.builder().build())

        consumer(heartbeatInterval = Duration.ofMillis(50)).handleGroup(listOf(message("m1"), message("m2")))

        val first = requests.first()
        first.queueUrl() shouldBe QUEUE_URL
        first.entries().map { it.receiptHandle() } shouldContainExactly listOf("rh-m1", "rh-m2")
        first.entries().map { it.visibilityTimeout() }.distinct() shouldContainExactly listOf(60)
    }

    "takes one slot per group and asks for the message group id" {
        val requests = Collections.synchronizedList(mutableListOf<ReceiveMessageRequest>())
        val processed = Collections.synchronizedList(mutableListOf<String>())
        every { sqsClient.receiveMessage(capture(requests)) } returns
            CompletableFuture.completedFuture(
                ReceiveMessageResponse.builder()
                    .messages(message("a1", "account-a"), message("a2", "account-a"), message("b1", "account-b"))
                    .build()
            ) andThenAnswer {
                CompletableFuture.supplyAsync {
                    Thread.sleep(50)
                    ReceiveMessageResponse.builder().build()
                }
            }
        coEvery { processor.process(any()) } coAnswers {
            if (firstArg<String>() == "a1") delay(100)
            processed.add(firstArg())
        }
        val scope = AppCoroutineScope()

        consumer(scope, maxConcurrency = 3).onApplicationEvent(mockk<StartupEvent>())

        try {
            eventually(5.seconds) {
                processed.toSet() shouldBe setOf("a1", "a2", "b1")
            }
            processed.indexOf("a1") shouldBe processed.indexOf("a2") - 1
            requests.first().maxNumberOfMessages() shouldBe 3
            requests.first().messageSystemAttributeNames() shouldContain MessageSystemAttributeName.MESSAGE_GROUP_ID
        } finally {
            scope.shutdown()
        }
    }
})
