package io.smileinspector.webhookservice.controller

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.micronaut.context.env.Environment
import io.micronaut.http.HttpStatus
import io.micronaut.http.client.HttpClient
import io.micronaut.http.client.annotation.Client
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import io.smileinspector.webhookservice.config.DynamoDbTestContainer
import io.smileinspector.webhookservice.dto.HealthCheckResponseDto
import io.smileinspector.webhookservice.repository.TestWebhookConfigurationsTable
import kotlin.jvm.java

@MicronautTest(transactional = false, environments = [Environment.TEST])
class HealthCheckControllerTest(
    @Client("/") val client: HttpClient,
    private val testTable: TestWebhookConfigurationsTable,
) : StringSpec() {

    companion object {
        private val dynamoDBContainer = DynamoDbTestContainer()

        init {
            dynamoDBContainer.start()
        }
    }

    init {
        "returns OK to /status" {
            val response = client.toBlocking().exchange("/status", HealthCheckResponseDto::class.java)
            val body = response.body()

            response.status() shouldBe HttpStatus.OK
            body.status shouldBe "UP"
            body.message shouldBe "OK"
            body.application shouldBe "webhook-service"
        }

        "returns UP to /v1/webhook-configurations/health when the database answers" {
            testTable.recreate()

            val response = client.toBlocking().exchange("/v1/webhook-configurations/health", HealthCheckResponseDto::class.java)

            response.status() shouldBe HttpStatus.OK
            response.body().status shouldBe "UP"
        }
    }
}
