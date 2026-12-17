package io.smileinspector.webhookservice.config

import io.micronaut.openapi.annotation.OpenAPIGroupInfo
import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityScheme
import io.swagger.v3.oas.annotations.tags.Tag

private const val API_TITLE = "Webhook API"
private const val API_DESCRIPTION =
    "The Webhook API lets an account configure the HTTPS endpoints SmileInspector calls when case events happen. " +
        "Each webhook gets its own token that is sent as `Authorization: Bearer <token>` on every call."

@OpenAPIDefinition(
    info = Info(title = API_TITLE, version = "1.0.0", description = API_DESCRIPTION),
    security = [SecurityRequirement(name = "BearerAuth")]
)
@SecurityScheme(
    name = "BearerAuth",
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
    bearerFormat = "JWT",
    `in` = SecuritySchemeIn.HEADER
)
@OpenAPIGroupInfo(
    names = ["public"],
    info = OpenAPIDefinition(
        info = Info(title = API_TITLE, version = "1.0.0", description = API_DESCRIPTION),
        security = [SecurityRequirement(name = "BearerAuth")],
        tags = [
            Tag(name = "Webhook Configurations", description = "Webhook endpoints configured per event type"),
            Tag(name = "Webhook Deliveries", description = "Delivery history of account webhooks"),
        ]
    )
)
@OpenAPIGroupInfo(
    names = ["private"],
    info = OpenAPIDefinition(
        info = Info(title = "$API_TITLE (Private)", version = "1.0.0", description = API_DESCRIPTION),
        security = [SecurityRequirement(name = "BearerAuth")],
        tags = [
            Tag(name = "Webhook Configurations", description = "Webhook endpoints configured per event type"),
            Tag(name = "Account Webhook Configurations", description = "Root admin access to webhooks of any account"),
            Tag(name = "Webhook Deliveries", description = "Delivery history of account webhooks"),
        ]
    )
)
class OpenApiConfig
