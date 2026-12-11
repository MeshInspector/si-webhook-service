package io.smileinspector.webhookservice.repository

import io.micronaut.context.annotation.Property
import io.smileinspector.webhookservice.entity.WebhookConfiguration
import jakarta.inject.Singleton
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactive.asFlow
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import software.amazon.awssdk.services.dynamodb.model.ResourceInUseException

@Singleton
class TestWebhookConfigurationsTable(
    dynamoDbClient: DynamoDbEnhancedAsyncClient,
    @Property(name = "dynamodb.webhook-configurations-table-name") tableName: String,
) {

    private val table = dynamoDbClient.table(tableName, TableSchema.fromBean(WebhookConfiguration::class.java))

    suspend fun recreate() {
        try {
            table.createTable().await()
        } catch (_: ResourceInUseException) {
        }
        table.scan().items().asFlow().toList().forEach { table.deleteItem(it).await() }
    }
}
