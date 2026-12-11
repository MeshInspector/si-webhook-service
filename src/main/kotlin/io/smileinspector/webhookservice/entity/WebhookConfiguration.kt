package io.smileinspector.webhookservice.entity

import io.micronaut.serde.annotation.Serdeable
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbAttribute
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbBean
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbPartitionKey
import software.amazon.awssdk.enhanced.dynamodb.mapper.annotations.DynamoDbSortKey

@Serdeable
@DynamoDbBean
data class WebhookConfiguration(
    @get:DynamoDbPartitionKey
    @get:DynamoDbAttribute("accountUid")
    var accountUid: String = "",

    @get:DynamoDbSortKey
    @get:DynamoDbAttribute("eventType")
    var eventType: String = "",

    @get:DynamoDbAttribute("url")
    var url: String = "",

    @get:DynamoDbAttribute("token")
    var token: String = "",

    @get:DynamoDbAttribute("createdAt")
    var createdAt: String = "",

    @get:DynamoDbAttribute("createdByUid")
    var createdByUid: String = "",

    @get:DynamoDbAttribute("updatedAt")
    var updatedAt: String = "",

    @get:DynamoDbAttribute("updatedByUid")
    var updatedByUid: String = "",
)
