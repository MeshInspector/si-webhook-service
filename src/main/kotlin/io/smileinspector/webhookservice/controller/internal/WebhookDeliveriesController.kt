package io.smileinspector.webhookservice.controller.internal

import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.QueryValue
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.webhookservice.annotation.PermissionsAllowed
import io.smileinspector.webhookservice.auth.permission.Permission
import io.smileinspector.webhookservice.dto.WebhookDeliveryListResponseDto
import io.smileinspector.webhookservice.service.WebhookConfigurationsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID

@Controller("/v1/webhook-configurations/deliveries")
@Tag(name = "Webhook Deliveries")
@OpenAPIGroup("private")
open class WebhookDeliveriesController(
    private val webhookConfigurationsService: WebhookConfigurationsService,
) {

    @Get
    @PermissionsAllowed(Permission.ROOT_ADMIN)
    @Operation(
        summary = "List webhook deliveries of an account",
        description = "Delivery attempts, newest first. Pass `nextCursor` of a page as `cursor` to get the next page.",
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun list(
        @QueryValue accountUid: UUID,
        @QueryValue eventType: String?,
        @QueryValue status: String?,
        @QueryValue cursor: String?,
        @QueryValue(defaultValue = "50") limit: Int,
    ): WebhookDeliveryListResponseDto =
        webhookConfigurationsService.findDeliveries(accountUid, eventType, status, cursor, limit)
}
