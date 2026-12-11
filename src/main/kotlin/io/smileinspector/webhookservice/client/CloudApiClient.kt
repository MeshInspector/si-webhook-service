package io.smileinspector.webhookservice.client

import io.micronaut.http.HttpHeaders
import io.micronaut.http.annotation.Get
import io.micronaut.http.annotation.Header
import io.micronaut.http.client.annotation.Client
import io.micronaut.retry.annotation.Retryable
import io.smileinspector.webhookservice.client.dto.PermissionsResponseDto

@Client(id = "cloud-api")
@Retryable(attempts = "3", delay = "100ms")
interface CloudApiClient {
    @Get(value = "/v1/users/current/permissions")
    suspend fun fetchPermissions(@Header(HttpHeaders.AUTHORIZATION) bearer: String): PermissionsResponseDto
}
