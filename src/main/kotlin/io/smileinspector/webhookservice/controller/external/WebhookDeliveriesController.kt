package io.smileinspector.webhookservice.controller.external

import io.micronaut.http.MediaType
import io.micronaut.http.annotation.Controller
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Produces
import io.micronaut.http.annotation.QueryValue
import io.micronaut.openapi.annotation.OpenAPIGroup
import io.smileinspector.webhookservice.annotation.PermissionsAllowed
import io.smileinspector.webhookservice.auth.context.UserSecurityContext
import io.smileinspector.webhookservice.auth.permission.Permission
import io.smileinspector.webhookservice.dto.WebhookDeliveryListResponseDto
import io.smileinspector.webhookservice.service.WebhookConfigurationsService
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.tags.Tag
import java.util.UUID

@Controller("/v1/webhook-configurations/deliveries")
@Tag(name = "Webhook Deliveries")
@OpenAPIGroup("public", "private")
open class WebhookDeliveriesController(
    private val webhookConfigurationsService: WebhookConfigurationsService,
    private val userSecurityContext: UserSecurityContext,
) {

    @Get
    @PermissionsAllowed(Permission.ROOT_ADMIN, Permission.MANAGE_WEBHOOK_CONFIGURATIONS)
    @Operation(
        summary = "List webhook deliveries",
        description = "Delivery attempts of the current account, newest first, kept for 30 days. " +
            "Pass `nextCursor` of a page as `cursor` to get the next page.",
    )
    @Produces(MediaType.APPLICATION_JSON)
    open suspend fun list(
        @Parameter(description = "Root admin only: the account to read instead of the current one")
        @QueryValue accountUid: UUID?,
        @QueryValue eventType: String?,
        @QueryValue status: String?,
        @QueryValue cursor: String?,
        @QueryValue(defaultValue = "50") limit: Int,
    ): WebhookDeliveryListResponseDto =
        webhookConfigurationsService.findDeliveries(targetAccount(accountUid), eventType, status, cursor, limit)

    private fun targetAccount(accountUid: UUID?): UUID = when {
        accountUid == null -> userSecurityContext.getAccountUid()
        userSecurityContext.hasRootPermission() -> accountUid
        else -> throw IllegalAccessException("Only root admins can read deliveries of another account")
    }
}
