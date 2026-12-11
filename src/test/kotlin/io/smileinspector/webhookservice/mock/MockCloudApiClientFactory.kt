package io.smileinspector.webhookservice.mock

import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import io.mockk.mockk
import io.smileinspector.webhookservice.client.CloudApiClient
import jakarta.inject.Singleton

@Factory
class MockCloudApiClientFactory {

    @Replaces(CloudApiClient::class)
    @Singleton
    fun mockCloudApiClient(): CloudApiClient = mockk(relaxed = true)
}
