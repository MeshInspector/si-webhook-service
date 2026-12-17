package io.smileinspector.webhookservice.controller.external

import io.micronaut.http.HttpStatus
import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Body
import io.micronaut.http.annotation.Consumes
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Delete
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Post
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.Put
import io.micronaut.http.annotation.Status
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.webhookservice.annotation.PermissionsAllowed
import io.smileinspector.webhookservice.auth.permission.Permission
import io.smileinspector.webhookservice.dto.SaveWebhookConfigurationRequestDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationDto
import io.smileinspector.webhookservice.dto.WebhookConfigurationListResponseDto
import io.smileinspector.webhookservice.dto.WebhookEventTypesResponseDto
import io.smileinspector.webhookservice.dto.WebhookTestResultDto
import io.smileinspector.webhookservice.service.WebhookConfigurationsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid

@Controller("/v1/webhook-configurations")
@Tag(name = "Webhook Configurations")
@OpenAPIGroup("public", "private")
open class WebhookConfigurationsController(
    private val webhookConfigurationsService: WebhookConfigurationsService,
) {

    @Get("/event-types")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_WEBHOOK_CONFIGURATIONS)
    @Operation(summary = "List webhook event types", description = "Event types a webhook can be configured for.")
    @Produces(MediaType.APPLICATION_JSON)
    open fun getEventTypes(): WebhookEventTypesResponseDto =
        WebhookEventTypesResponseDto(webhookConfigurationsService.getEventTypes())

    @Get
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_WEBHOOK_CONFIGURATIONS)
    @Operation(
        summary = "List webhook configurations",
        description = "Webhook configurations of the current account with masked tokens.",
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun list(): WebhookConfigurationListResponseDto =
        WebhookConfigurationListResponseDto(webhookConfigurationsService.findByAccount())

    @Get("/{eventType}")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_WEBHOOK_CONFIGURATIONS)
    @Operation(
        summary = "Get webhook configuration",
        description = "Webhook configuration of the current account for the event type, including the full token.",
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun get(eventType: String): WebhookConfigurationDto =
        webhookConfigurationsService.get(eventType)

    @Put("/{eventType}")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_WEBHOOK_CONFIGURATIONS)
    @Operation(
        summary = "Set webhook configuration",
        description = "Creates or replaces the webhook for the event type and issues a new token. " +
            "The token is sent as `Authorization: Bearer <token>` on every webhook call; the previous token stops working.",
    )
    @Consumes(MediaType.APPLICATION_JSON)
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun save(
        eventType: String,
        @Valid @Body request: SaveWebhookConfigurationRequestDto,
    ): WebhookConfigurationDto =
        webhookConfigurationsService.save(eventType, request.url)

    @Post("/{eventType}/test")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_WEBHOOK_CONFIGURATIONS)
    @Operation(
        summary = "Send test event",
        description = "Sends a sample event of the type to the configured webhook once, with the header " +
            "`X-Webhook-Test: true`, and returns how the endpoint answered. The test is not saved to the delivery history.",
    )
    @Consumes(MediaType.ALL)
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun sendTest(eventType: String): WebhookTestResultDto =
        webhookConfigurationsService.sendTest(eventType)

    @Delete("/{eventType}")
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_WEBHOOK_CONFIGURATIONS)
    @Operation(summary = "Delete webhook configuration")
    @Consumes(MediaType.ALL)
    @Status(HttpStatus.NO_CONTENT)
    open suspend fun delete(eventType: String) {
        webhookConfigurationsService.delete(eventType)
    }
}
