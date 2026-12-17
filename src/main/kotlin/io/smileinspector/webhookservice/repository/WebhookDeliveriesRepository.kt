package io.smileinspector.webhookservice.repository

import io.micronaut.context.annotation.Property
import io.smileinspector.webhookservice.entity.WebhookDelivery
import jakarta.inject.Singleton
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.future.await
import kotlinx.coroutines.reactive.asFlow
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbAsyncTable
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient
import software.amazon.awssdk.enhanced.dynamodb.Expression
import software.amazon.awssdk.enhanced.dynamodb.Key
import software.amazon.awssdk.enhanced.dynamodb.TableSchema
import software.amazon.awssdk.enhanced.dynamodb.model.QueryConditional
import software.amazon.awssdk.enhanced.dynamodb.model.QueryEnhancedRequest
import software.amazon.awssdk.services.dynamodb.model.AttributeValue
import java.util.UUID

@Singleton
class WebhookDeliveriesRepository(
    dynamoDbClient: DynamoDbEnhancedAsyncClient,
    @Property(name = "dynamodb.webhook-deliveries-table-name") private val tableName: String,
) {

    private val table: DynamoDbAsyncTable<WebhookDelivery> = dynamoDbClient
        .table(tableName, TableSchema.fromBean(WebhookDelivery::class.java))

    suspend fun save(delivery: WebhookDelivery) {
        table.putItem(delivery).await()
    }

    suspend fun find(accountUid: UUID, deliveryId: String): WebhookDelivery? =
        table.getItem(Key.builder().partitionValue(accountUid.toString()).sortValue(deliveryId).build()).await()

    suspend fun findByAccountUid(
        accountUid: UUID,
        eventType: String?,
        status: String?,
        afterDeliveryId: String?,
        limit: Int,
    ): List<WebhookDelivery> {
        val request = QueryEnhancedRequest.builder()
            .queryConditional(QueryConditional.keyEqualTo(Key.builder().partitionValue(accountUid.toString()).build()))
            .scanIndexForward(false)
            .limit(limit)
        filterOf(eventType, status)?.let { request.filterExpression(it) }
        afterDeliveryId?.let {
            request.exclusiveStartKey(
                mapOf(
                    "accountUid" to AttributeValue.fromS(accountUid.toString()),
                    "deliveryId" to AttributeValue.fromS(it),
                )
            )
        }
        return table.query(request.build()).items().asFlow().take(limit).toList()
    }

    private fun filterOf(eventType: String?, status: String?): Expression? {
        val fields = listOfNotNull(eventType?.let { "eventType" to it }, status?.let { "status" to it })
        if (fields.isEmpty()) return null
        return Expression.builder()
            .expression(fields.joinToString(" AND ") { (name, _) -> "#$name = :$name" })
            .expressionNames(fields.associate { (name, _) -> "#$name" to name })
            .expressionValues(fields.associate { (name, value) -> ":$name" to AttributeValue.fromS(value) })
            .build()
    }
}
