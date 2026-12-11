package io.smileinspector.webhookservice.config

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.micronaut.context.ApplicationContext
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest
import software.amazon.awssdk.services.sqs.SqsAsyncClient

@MicronautTest
class SqsConfigTest(
    private val context: ApplicationContext,
) : StringSpec({

    "provides a single SqsAsyncClient" {
        context.getBeanDefinitions(SqsAsyncClient::class.java).size shouldBe 1
    }
})
