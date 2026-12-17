package io.smileinspector.webhookservice.entity

import io.micronaut.serde.annotation.Serdeable
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey

@Serdeable
@DynamoDbBean
data class WebhookDelivery(
    @get:DynamoDbPartitionKey
    @get:DynamoDbAttribute("accountUid")
    var accountUid: String = "",

    @get:DynamoDbSortKey
    @get:DynamoDbAttribute("deliveryId")
    var deliveryId: String = "",

    @get:DynamoDbAttribute("eventId")
    var eventId: String = "",

    @get:DynamoDbAttribute("eventType")
    var eventType: String = "",

    @get:DynamoDbAttribute("url")
    var url: String = "",

    @get:DynamoDbAttribute("status")
    var status: String = "",

    @get:DynamoDbAttribute("attempts")
    var attempts: Int = 0,

    @get:DynamoDbAttribute("httpStatus")
    var httpStatus: Int? = null,

    @get:DynamoDbAttribute("error")
    var error: String? = null,

    @get:DynamoDbAttribute("durationMs")
    var durationMs: Long = 0,

    @get:DynamoDbAttribute("createdAt")
    var createdAt: String = "",

    @get:DynamoDbAttribute("expiresAt")
    var expiresAt: Long = 0,

    @get:DynamoDbAttribute("payload")
    var payload: String? = null,
)
