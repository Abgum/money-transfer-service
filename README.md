# Money Transfer and Notification Service

A customer sends money from one account to another. The system moves the money with double-entry bookkeeping, records the action in an audit log, and notifies both parties by SMS and email.

The project is about keeping the money right in three situations:

- A hundred transfers hit the same account at once: the balance never goes negative.
- The same request arrives twice: the money moves once.
- Kafka or the notification provider goes down: no transfer is lost, and the notification arrives later.

Java 21, Spring Boot 3.5, PostgreSQL 17, Kafka 3.9, Keycloak 26, Flyway, Resilience4j, Testcontainers.

## Running it

You only need Docker; Java does not have to be installed.

```bash
docker compose up -d --build --wait
./scripts/demo.sh
```

`demo.sh` tries the situations above on the running system: a repeated request, 100 simultaneous transfers and a provider outage. At the end it compares every balance with the ledger. It needs `curl` and `jq`.

| Address | What |
|---|---|
| http://localhost:18080/swagger-ui.html | API documentation |
| http://localhost:18081 | Keycloak (`admin` / `admin`) |
| http://localhost:18082/__admin/requests | SMS and emails received by the fake provider |
| `localhost:15432` | PostgreSQL (`money_transfer` / `money_transfer`) |

The demo users are `ayse` and `mehmet` (customers) and `operator` (operations). The password is `demo123` for all of them.

```bash
TOKEN=$(curl -s http://localhost:18081/realms/bank/protocol/openid-connect/token \
  -d grant_type=password -d client_id=transfer-cli -d username=ayse -d password=demo123 | jq -r .access_token)

curl -i -X POST http://localhost:18080/api/v1/transfers \
  -H "Authorization: Bearer $TOKEN" -H "Idempotency-Key: rent-2026-12" -H 'Content-Type: application/json' \
  -d '{"fromAccountId":"a0000000-0000-4000-8000-000000000101","toIban":"TR159999900000000000000201","amount":250.00,"currency":"TRY","description":"Rent"}'
```

For metrics, run `docker compose --profile monitoring up -d` and open http://localhost:18090 (Prometheus).

## Architecture

```mermaid
flowchart LR
    client[Client] -->|JWT + Idempotency-Key| api
    keycloak[Keycloak] -.->|public keys| api

    subgraph app[app container]
        api[REST API]
        relay[Outbox relay]
    end

    api -->|one transaction| db[(PostgreSQL<br/>accounts, ledger,<br/>outbox, audit)]
    relay -->|pending events| db
    relay --> topic[[transfer.completed]]

    subgraph worker[notification-consumer container]
        consumer[Consumer]
    end

    topic --> consumer
    consumer -->|circuit breaker| provider[SMS / email<br/>provider]
    consumer -.->|failure| retry[[retry topics]]
    retry -.-> consumer
    retry -.->|attempts used up| dlt[[dead-letter topic]]
    consumer --> db
```

There is one codebase and one image. Two containers run that image with different settings: one is the API and the relay, the other is the consumer.

### What happens during a transfer

Steps 1 to 6 are a single database transaction. If any of them fails, none of them is written.

1. The `Idempotency-Key` is claimed. If it was used before, the result of the first transfer is returned.
2. Both accounts are locked with `SELECT ... FOR UPDATE`, in id order.
3. Ownership, account status, currency and balance are checked.
4. The transfer and two ledger entries (a debit and a credit) are written, and the balances are updated.
5. The `transfer.completed` event is written to the outbox table.
6. The audit record is written and the transaction commits.
7. The relay moves the event to Kafka and marks the row once the broker has confirmed it.
8. The consumer sends four notifications: SMS and email, for both parties.

Code: [TransferExecutor](src/main/java/com/moneytransfer/transfer/TransferExecutor.java), [OutboxRelay](src/main/java/com/moneytransfer/outbox/OutboxRelay.java), [NotificationDeliveryService](src/main/java/com/moneytransfer/notification/NotificationDeliveryService.java).

## Design decisions

### The balance lives in the ledger and on the account

The source of truth is the `ledger_entries` table: a balance is the sum of credits minus the sum of debits. The table is append-only; a trigger blocks `UPDATE` and `DELETE`.

`accounts.balance` is a summary of that sum, updated in the same transaction. It exists for two reasons: a request does not have to add up thousands of rows, and there is a row to lock. The code keeps the two from drifting apart, because `Account.debit` and `Account.credit`, the only methods that change a balance, also produce the ledger entry. `GET /ops/reconciliation` compares them.

### Pessimistic locking

On a busy account, conflicts are the rule rather than the exception. With optimistic locking every conflicting transaction starts over, so when a hundred requests hit one account most of the work is wasted. With a row lock the requests queue up and each one runs once.

Locks are short, because there are no network calls inside the transaction. A request waits at most 5 seconds for a lock, after which the client gets a `503` with `Retry-After`. Accounts are always locked in id order, so two transfers in opposite directions cannot deadlock.

### READ COMMITTED

Correctness comes from the row lock, not from the isolation level. Whoever gets the lock reads the latest committed balance. Under `REPEATABLE READ`, a transaction waiting for the lock would fail with "could not serialize access" and would need retry code.

### Idempotency in the same transaction

The key is written with `INSERT ... ON CONFLICT DO NOTHING`, in the same transaction as the transfer. A second request arriving at the same moment waits on the unique index. If the first one commits, the second returns its result; if the first rolls back, the second does the transfer itself. With "look first, insert if missing", both requests could be told the key is missing.

The same key with a different body returns `422`. A rejected request does not use up its key.

### Transactional outbox

The database and Kafka do not share a transaction. If we wrote to Kafka after the commit, a crash in between would lose the notification. If we wrote before the commit, a rolled-back transfer could still trigger one. With an outbox, the event is stored in the database together with the transfer and moved to Kafka afterwards.

The guarantee is "at least once", so an event may arrive twice. The consumer handles that with a unique constraint on `(event_id, kind, channel)`, and passes the notification id to the provider as its `Idempotency-Key`.

A CDC tool such as Debezium does the same without polling the table, but at this scale it is not worth running another system.

### Failed notifications

A failed event moves to a retry topic while the main topic keeps flowing. The delay grows from 2 seconds to 5 minutes, and 9 attempts ride out an outage of about 20 minutes on their own. In a longer outage the event goes to the dead-letter topic, the notification becomes `FAILED`, and an operations user restarts it with `POST /ops/notifications/{id}/retry`.

The circuit breaker avoids waiting for a timeout on every call to a provider that is down.

### Security

The application is an OAuth2 Resource Server. It never sees a password; it verifies the signature, expiry, issuer and audience of JWTs signed by Keycloak. Roles are checked per URL, while "does this account belong to them" is checked in the service. Someone else's account returns `404` rather than `403`, so not even its existence leaks.

### Audit and personal data

These rules follow KVKK, Turkey's data protection law.

- Transfers, account views, rejections and unauthorized attempts are written to `audit_logs`, which is also append-only.
- A rejected transfer is recorded separately, after its transaction has rolled back. Otherwise the rollback would erase the record too.
- Kafka events and URLs contain no IBAN, name, phone number or email.
- Every log line is masked before it is written: `TR** **** 0201`. This includes exception messages.

## When something breaks

| What happens | Transfer | Notification |
|---|---|---|
| Kafka is down | Not affected | Waits in the outbox, goes out when Kafka is back |
| The provider is down | Not affected | Waits in the retry topics, goes out when the provider is back |
| The application crashes before the commit | Never happened; can be repeated with the same key | Not created |
| The application crashes right after the commit | Permanent | The event is in the outbox and goes out after restart |
| The relay crashes after writing to Kafka but before marking the row | Not affected | The event arrives twice; the consumer skips the second |
| Keycloak is down | Existing tokens work as long as the public keys are cached | Not affected |

## API

All paths are under `/api/v1`. Errors are returned as `application/problem+json` with a stable `code` and a `correlationId`.

| Method and path | Who | What |
|---|---|---|
| `POST /transfers` | Customer | Sends money; `Idempotency-Key` is required |
| `GET /transfers/{id}` | Both parties, operations | Transfer details |
| `GET /accounts`, `/accounts/{id}` | Owner, operations | Account and balance |
| `GET /accounts/{id}/entries` | Owner, operations | Account statement |
| `GET /ops/audit-logs` | Operations | Audit records |
| `GET /ops/reconciliation` | Operations | Balances compared with the ledger |
| `GET /ops/notifications?status=FAILED` | Operations | Notifications that could not be sent |
| `POST /ops/notifications/{id}/retry` | Operations | Puts a notification back in the queue |

## Tests

```bash
./mvnw test      # unit tests
./mvnw verify    # + integration tests, requires Docker
```

The integration tests run against real PostgreSQL and Kafka containers, over HTTP, with properly signed JWTs.

| Claim | Test |
|---|---|
| Balances stay consistent under 100 simultaneous requests, with no deadlock | [TransferConcurrencyIT](src/test/java/com/moneytransfer/transfer/TransferConcurrencyIT.java) |
| The same request sent 20 times at once moves the money once | [IdempotencyIT](src/test/java/com/moneytransfer/transfer/IdempotencyIT.java) |
| A transfer survives a provider outage and the notification arrives in the end | [NotificationFlowIT](src/test/java/com/moneytransfer/notification/NotificationFlowIT.java) |
| The ledger cannot be changed, and statements cause no N+1 queries | [LedgerIT](src/test/java/com/moneytransfer/ledger/LedgerIT.java) |
| Invalid tokens and other people's accounts are rejected | [SecurityIT](src/test/java/com/moneytransfer/security/SecurityIT.java) |

## Moving to Oracle

- **Dependencies:** `ojdbc11` and `flyway-database-oracle`.
- **Types:** `RAW(16)` for `UUID`, `TIMESTAMP WITH TIME ZONE` for `TIMESTAMPTZ`, and `JSON` (21c and later) or `CLOB ... IS JSON` for `JSONB`.
- **Idempotency:** there is no `ON CONFLICT DO NOTHING`. Use a plain `INSERT` and catch `ORA-00001`; in Oracle a failed statement does not break the transaction.
- **Outbox query:** `SKIP LOCKED` exists, but `FETCH FIRST` cannot be combined with `FOR UPDATE`. Limit the rows with `ROWNUM` or a cursor.
- **Partial index:** replace it with a function-based index that returns `NULL` for published rows.
- **Lock timeout:** `FOR UPDATE WAIT 5` instead of `lock_timeout`.
- **Trigger:** rewrite `reject_mutation` in PL/SQL.
- **Empty strings:** Oracle treats `''` as `NULL`.

`READ COMMITTED` is the default in Oracle too, so the locking logic stays the same.

## Kubernetes and OpenShift

- Two Deployments from the same image, `app` and `notification-consumer`. Only the environment variables differ.
- Probes are on port 9000: `/actuator/health/liveness` and `/actuator/health/readiness`. Do not expose this port through an Ingress or Route.
- `app` can run with several replicas; `SKIP LOCKED` keeps the relays from picking up the same event. When adding consumer replicas, give each one `partitions / replicas` threads, because threads beyond the partition count sit idle.
- Run Flyway as a separate Job before the application. Passwords come from a Secret.
- The image runs as a non-root user.

## Limits

- One currency, and transfers within the bank only. No foreign exchange and no interbank payments.
- There is no API for creating customers or accounts; the demo data comes from Flyway.
- Nothing cleans up published outbox rows or old idempotency keys. A real environment would need that.
- The demo client uses the password grant to keep the examples short. A real application should use Authorization Code with PKCE.
- The demo Kafka has a single node. A real environment should have `replication-factor` 3 and `min.insync.replicas` 2.
