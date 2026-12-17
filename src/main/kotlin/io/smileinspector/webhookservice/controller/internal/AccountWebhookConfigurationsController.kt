package io.smileinspector.webhookservice.controller.internal

import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Delete
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Put
import io.micronaut.http.annotation.QueryValue
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.webhookservice.annotation.PermissionsAllowed
import io.smileinspector.webhookservice.auth.permission.Permission
import io.smileinspector.webhookservice.dto.SaveWebhookConfigurationRequestDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationListResponseDto
import io.smileinspector.webhookservice.dto.WebhookDeliveryListResponseDto
import io.smileinspector.webhookservice.service.WebhookConfigurationsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import java.util.UUID

@Controller("/v1/webhook-configurations/admin")
@Tag(name = "Account Webhook Configurations")
@OpenAPIGroup("private")
@PermissionsAllowed(Permission.ROOT_ADMIN)
open class AccountWebhookConfigurationsController(
    private val webhookConfigurationsService: WebhookConfigurationsService,
) {

    @Get
    @Operation(summary = "List webhook configurations of an account", description = "Tokens are masked.")
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun list(@QueryValue accountUid: UUID): WebhookConfigurationListResponseDto =
        WebhookConfigurationListResponseDto(webhookConfigurationsService.findByAccount(accountUid))

    @Get("/deliveries")
    @Operation(
        summary = "List webhook deliveries of an account",
        description = "Delivery attempts, newest first. Pass `nextCursor` of a page as `cursor` to get the next page.",
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun listDeliveries(
        @QueryValue accountUid: UUID,
        @QueryValue eventType: String?,
        @QueryValue status: String?,
        @QueryValue cursor: String?,
        @QueryValue(defaultValue = "50") limit: Int,
    ): WebhookDeliveryListResponseDto =
        webhookConfigurationsService.findDeliveries(accountUid, eventType, status, cursor, limit)

    @Get("/{eventType}")
    @Operation(
        summary = "Get webhook configuration of an account",
        description = "Webhook configuration for the event type, including the full token.",
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun get(eventType: String, @QueryValue accountUid: UUID): WebhookConfigurationDto =
        webhookConfigurationsService.get(eventType, accountUid)

    @Put("/{eventType}")
    @Operation(
        summary = "Set webhook configuration of an account",
        description = "Creates or replaces the webhook for the event type and issues a new token. " +
            "The previous token stops working.",
    )
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun save(
        eventType: String,
        @QueryValue accountUid: UUID,
        @Valid @Body request: SaveWebhookConfigurationRequestDto,
    ): WebhookConfigurationDto =
        webhookConfigurationsService.save(eventType, request.url, accountUid)

    @Delete("/{eventType}")
    @Operation(summary = "Delete webhook configuration of an account")
    @Consumes(MediaType.ALL)
    @Status(HttpStatus.NO_CONTENT)
    open suspend fun delete(eventType: String, @QueryValue accountUid: UUID) {
        webhookConfigurationsService.delete(eventType, accountUid)
    }
}
