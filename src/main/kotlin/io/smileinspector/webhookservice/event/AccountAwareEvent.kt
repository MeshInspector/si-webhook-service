package io.smileinspector.webhookservice.event

import java.util.UUID

abstract class AccountAwareEvent : BaseEvent() {
    abstract val accountUid: UUID
}
