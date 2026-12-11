package io.smileinspector.webhookservice.event

import io.micronaut.serde.annotation.Serdeable
import java.util.UUID

interface EventData

@Serdeable
data class CaseData(
    val caseCode: String,
) : EventData

@Serdeable
data class CaseStatusChangedData(
    val caseCode: String,
    val fromStatus: String?,
    val toStatus: String,
) : EventData

@Serdeable
data class CaseLockData(
    val caseCode: String,
    val userUid: UUID,
) : EventData

@Serdeable
data class RevisionApprovedData(
    val caseCode: String,
    val revisionUid: String,
    val initiatedBy: String? = null,
    val initiatedByUid: UUID? = null,
) : EventData

@Serdeable
data class RevisionRejectedData(
    val caseCode: String,
    val revisionUid: String,
    val initiatedBy: String? = null,
    val initiatedByUid: UUID? = null,
    val comment: String? = null,
) : EventData
