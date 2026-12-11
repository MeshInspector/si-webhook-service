package io.smileinspector.webhookservice.event

import com.fasterxml.jackson.annotation.JsonProperty
import io.micronaut.json.tree.JsonNode
import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

@Serdeable
data class EventBridgeEnvelope(
    @JsonProperty("detail-type")
    val detailType: String,
    val time: String,
    val detail: JsonNode,
)

@Serdeable
data class AccountEventDetail(
    val eventId: UUID,
    val accountUid: UUID?,
    val version: Int,
    val data: JsonNode,
)
