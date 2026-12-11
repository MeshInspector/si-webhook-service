package io.smileinspector.webhookservice

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.micronaut.context.env.Environment
import io.micronaut.runtime.EmbeddedApplication
import io.micronaut.test.extensions.kotest5.annotation.MicronautTest

@MicronautTest(environments = [Environment.TEST])
class WebhookServiceTest(private val application: EmbeddedApplication<*>) : StringSpec({
    "server is running" {
        application.isRunning shouldBe true
    }
})
