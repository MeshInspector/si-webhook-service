package io.smileinspector.webhookservice.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.every
import io.mockk.mockk
import io.smileinspector.webhookservice.webhook.HostResolver
import jakarta.inject.Singleton
import java.net.InetAddress

@Factory
class MockHostResolverFactory {

    @Singleton
    @Replaces(HostResolver::class)
    fun mockHostResolver(): HostResolver = mockk {
        every { resolve(any()) } returns listOf(InetAddress.getByName("93.184.215.14"))
    }
}
