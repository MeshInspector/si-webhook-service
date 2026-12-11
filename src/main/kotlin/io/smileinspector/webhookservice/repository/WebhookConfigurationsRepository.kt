package io.smileinspector.webhookservice.repository

import io.github.oshai.kotlinlogging.KotlinLogging
import io.micronaut.context.annotation.Property
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import io.smileinspector.webhookservice.entity.WebhookEventType
import jakarta.inject.Singleton
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactive.asFlow
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbAsyncTable
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.enhanced.dynamodb.Key
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional
import java.util.UUID

private val logger = KotlinLogging.logger {}

private const val HEALTH_CHECK_KEY = "health-check"

@Singleton
class WebhookConfigurationsRepository(
    dynamoDbClient: DynamoDbEnhancedAsyncClient,
    @Property(name = "dynamodb.webhook-configurations-table-name") private val tableName: String,
) {

    private val table: DynamoDbAsyncTable<WebhookConfiguration> = dynamoDbClient
        .table(tableName, TableSchema.fromBean(WebhookConfiguration::class.java))

    suspend fun ping() {
        table.getItem(Key.builder().partitionValue(HEALTH_CHECK_KEY).sortValue(HEALTH_CHECK_KEY).build()).await()
    }

    suspend fun save(configuration: WebhookConfiguration): WebhookConfiguration {
        logger.info { "Saving webhook configuration ${configuration.eventType} for account ${configuration.accountUid}" }
        table.putItem(configuration).await()
        return configuration
    }

    suspend fun find(accountUid: UUID, eventType: WebhookEventType): WebhookConfiguration? {
        return table.getItem(key(accountUid, eventType)).await()
    }

    suspend fun findByAccountUid(accountUid: UUID): List<WebhookConfiguration> {
        val queryConditional = QueryConditional.keyEqualTo(
            Key.builder()
                .partitionValue(accountUid.toString())
                .build()
        )
        return table.query(queryConditional).items().asFlow().toList()
    }

    suspend fun delete(accountUid: UUID, eventType: WebhookEventType): WebhookConfiguration? {
        logger.info { "Deleting webhook configuration $eventType for account $accountUid" }
        return table.deleteItem(key(accountUid, eventType)).await()
    }

    private fun key(accountUid: UUID, eventType: WebhookEventType): Key =
        Key.builder()
            .partitionValue(accountUid.toString())
            .sortValue(eventType.name)
            .build()
}
