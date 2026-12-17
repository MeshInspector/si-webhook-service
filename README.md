# webhook-service

SI webhooks delivery service. Owns the webhook configurations of every account and delivers domain events to them.

## API

`/v1/webhook-configurations` — CRUD of the account's webhooks, one per event type. Requires the
`manage_webhook_configurations` permission (role "Webhook Administrator" in UMS) or `root_admin`.

| Method | Path | Description |
|---|---|---|
| GET | `/v1/webhook-configurations/event-types` | Supported event types |
| GET | `/v1/webhook-configurations` | Account webhooks, tokens masked |
| GET | `/v1/webhook-configurations/{eventType}` | One webhook with the full token |
| PUT | `/v1/webhook-configurations/{eventType}` | Create or replace (`{ "url": "https://..." }`), issues a new token |
| DELETE | `/v1/webhook-configurations/{eventType}` | Delete |

Every webhook call carries `Authorization: Bearer <token>` of that webhook.

## Webhook delivery

The service consumes the shared EventBridge bus `domain-events` through its own SQS FIFO queue
`domain-events-webhook-service.fifo`. Producers publish with the standard `PutEvents` fields:

```kotlin
PutEventsRequestEntry.builder()
    .eventBusName("domain-events")
    .source("case-management-service")
    .detailType("case.status.changed")
    .detail("""{"eventId":"<uuid>","accountUid":"<uuid>","version":1,"data":{"caseCode":"...","fromStatus":"IN_REVIEW","toStatus":"APPROVED"}}""")
    .build()
```

| Webhook event type | `detail-type` | `data` |
|---|---|---|
| `CASE_CREATED` | `case.created` | `{ "caseCode" }` |
| `CASE_FILES_CHANGED` | `case.files.changed` | `{ "caseCode" }` |
| `REVISION_REJECTED` | `revision.rejected` | `{ "caseCode", "revisionUid", "initiatedBy", "initiatedByUid", "comment" }` |
| `REVISION_APPROVED` | `revision.approved` | `{ "caseCode", "revisionUid", "initiatedBy", "initiatedByUid" }` |
| `CASE_STATUS_CHANGED` | `case.status.changed` | `{ "caseCode", "fromStatus", "toStatus" }` |
| `CASE_LOCKED` | `case.locked` | `{ "caseCode", "userUid" }` |
| `CASE_UNLOCKED` | `case.unlocked` | `{ "caseCode", "userUid" }` |

`fromStatus` is `null` when the case had no status yet, `revisionUid` is an arbitrary string (not always a UUID),
`initiatedBy` is the full name (or email) and `initiatedByUid` the uid of the user who approved or rejected the
revision, `comment` is the optional rejection comment (`null` when none was given); all three are `null` in events
published before they were introduced,
`userUid` of the lock events is the user who locked or unlocked the case (an admin may unlock a case locked by someone
else).
All other `data` fields are required; an event missing one goes to the DLQ.

The queue receives only events with `detail.accountUid` (it is the FIFO message group); events of other types
are skipped. For a configured webhook the service sends
`POST <url>` with `Authorization: Bearer <token>`, `X-Webhook-Event-Id: <eventId>` and the body
`{ "eventId", "eventType": "CASE_STATUS_CHANGED", "accountUid", "time", "version", "data" }`, where `time` is the
EventBridge event time (set it with `.time(...)` on publish if it must differ from the publish time).
A failed call is retried 3 times after 100, 200 and 500 ms (network errors, timeouts, 5xx, 429), then dropped with an
error log. Messages that fail for our own reasons (DynamoDB, malformed event) go back to the queue and to
`domain-events-webhook-service-dlq.fifo` after 5 receives. Events EventBridge fails to deliver to the queue land in
`domain-events-webhook-service-delivery-dlq`.

Events of one account are processed strictly in the order they reached the queue, one at a time (FIFO message group
`accountUid`); accounts are processed in parallel, up to `DOMAIN_EVENTS_MAX_CONCURRENCY` (50) at once, so a tenant with
a slow endpoint only delays its own events. While a received batch of one account is processed, the consumer keeps its
unfinished messages invisible (heartbeat every 20s). A message that fails on our side stops its account until it is
redelivered or moved to the DLQ.
Each delivery to an account webhook (status, attempts, HTTP status, error) is saved to the `webhook-deliveries` table
for 30 days and is read through `GET /v1/webhook-configurations/deliveries` (the current account; root admins can pass
`accountUid`). `POST /v1/webhook-configurations/{eventType}/test` sends a sample event once with `X-Webhook-Test: true`
and returns how the endpoint answered; it is not saved to the history.
A failed delivery is not retried later. A root admin can send it again with
`POST /v1/webhook-configurations/admin/deliveries/resend?accountUid=&deliveryId=`: the payload saved with the delivery
goes to the current webhook of its event type with the same `X-Webhook-Event-Id`, and the result is saved as a new
delivery.
Event types are routed to a `DomainEventHandler` through a map in `DomainEventProcessor`; other services subscribe to the bus with their own
rule and queue.

Swagger: `/webhook-docs/public/`, `/webhook-docs/private/`.

## Local run

```
CLOUD_API_URL=https://api.dev.example.com \
DYNAMODB_WEBHOOK_CONFIGURATIONS_TABLE_NAME=webhook-configurations-table-dev \
DYNAMODB_WEBHOOK_DELIVERIES_TABLE_NAME=webhook-deliveries-table-dev \
DOMAIN_EVENTS_QUEUE_URL=https://sqs.us-east-1.amazonaws.com/<account>/domain-events-webhook-service.fifo \
./gradlew run
```

Without `DOMAIN_EVENTS_QUEUE_URL` the consumer is not started.

Tests need Docker (LocalStack DynamoDB): `./gradlew test`.

# License

The source code in this repository is licensed under the GNU General Public License v3.0 only (`GPL-3.0-only`). The full text is in [LICENSE](LICENSE).
