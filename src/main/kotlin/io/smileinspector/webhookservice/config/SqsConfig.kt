package io.smileinspector.webhookservice.config

import io.micronaut.aws.sdk.v2.service.sqs.SqsClientFactory
import io.micronaut.context.annotation.Bean
import io.micronaut.context.annotation.Factory
import io.micronaut.context.annotation.Replaces
import jakarta.inject.Singleton
import software.amazon.awssdk.auth.credentials.AwsCredentialsProvider
import software.amazon.awssdk.regions.Region
import software.amazon.awssdk.services.sqs.SqsAsyncClient

@Factory
class SqsConfig {

    @Bean(preDestroy = "close")
    @Singleton
    @Replaces(bean = SqsAsyncClient::class, factory = SqsClientFactory::class)
    fun sqsAsyncClient(
        region: Region,
        credentialsProvider: AwsCredentialsProvider
    ): SqsAsyncClient {
        return SqsAsyncClient.builder()
            .region(region)
            .credentialsProvider(credentialsProvider)
            .build()
    }
}
