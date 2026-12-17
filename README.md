# Payment Gateway

A Java 17 / Spring Boot service for the
[Checkout.com payment gateway assessment](https://github.com/cko-recruitment/#assessment).
Merchants submit card payments, the gateway validates them and asks the supplied bank simulator
for a decision, and merchants can later retrieve the result by payment ID.

> **Local demo only.** Use synthetic card data. Payments and idempotency records are kept in
> memory and are lost on restart. Every request is attributed to one configured merchant. The optional `reference` field is stored
> and returned verbatim, so never put card data or personal data in it.

## Contents

- [Quick start](#quick-start)
- [API](#api)
- [Idempotency](#idempotency)
- [Architecture](#architecture)
- [Design decisions](#design-decisions)
- [Tests and static analysis](#tests-and-static-analysis)
- [Configuration and observability](#configuration-and-observability)
- [Known limitations](#known-limitations)
- [Future work](#future-work)
- [Changes from the template](#changes-from-the-template)

---

## Quick start

Run all commands from the repository root. Use Docker with Compose v2
(replace `docker compose` with `docker-compose` if you use the standalone binary).
Pick **one** option so that only one gateway binds port 8090.

### Option A: everything in Docker (no JDK required)

```sh
docker compose up --build -d --wait
curl -fsS http://localhost:8090/actuator/health/readiness
```

Compose builds the gateway image, starts the bank simulator and waits until both are healthy.
The image build compiles the JAR but **does not run the tests**; see
[Tests](#tests-and-static-analysis). Compose publishes every port on `127.0.0.1` only.

### Option B: gateway on the host

Requires JDK 17. The Gradle wrapper is included.

```sh
docker compose up -d --wait bank_simulator
./gradlew bootRun
```

The simulator container still publishes on `127.0.0.1`. The gateway started by Gradle uses
Spring Boot's default bind address, so it listens on all network interfaces.

### Useful URLs

| URL | Purpose |
| --- | --- |
| http://localhost:8090/swagger-ui/index.html | Swagger UI |
| http://localhost:8090/v3/api-docs | OpenAPI document |
| http://localhost:8080 | Bank simulator (Mountebank imposter) |
| http://localhost:2525 | Mountebank admin; shows requests the gateway sent |

If a port is taken, see [Configuration](#configuration-and-observability).

### Stopping

- **Option B:** stop the gateway with Ctrl+C in the terminal running Gradle.
- **Containers:** run `docker compose down`, or `docker compose --profile monitoring down` if
  monitoring is enabled. Removing the containers also discards their in-memory data and logs.

---

## API

### Create a payment: `POST /api/v1/payments`

This example requests GBP 10.50. Card numbers and CVVs are JSON strings so that leading zeros
are preserved.

```sh
curl -i http://localhost:8090/api/v1/payments \
  -H 'Content-Type: application/json' \
  -d '{
    "card_number": "2222405343240001",
    "expiry_month": 12,
    "expiry_year": 2099,
    "currency": "GBP",
    "amount": 1050,
    "cvv": "012",
    "reference": "order-1001"
  }'
```

Approvals **and** declines return `201 Created`. The `Location` header holds the root-relative
lookup path, for example `Location: /api/v1/payments/550e8400-e29b-41d4-a716-446655440000`.
The response body is:

```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "status": "Authorized",
  "card_number_last_four": "0001",
  "expiry_month": 12,
  "expiry_year": 2099,
  "currency": "GBP",
  "amount": 1050,
  "reference": "order-1001"
}
```

`reference` is omitted from the response when it was not supplied.

### Retrieve a payment: `GET /api/v1/payments/{id}`

Append the `Location` path from the preceding POST response to the gateway's base URL
(`http://localhost:8090` locally). The UUID below is illustrative.

```sh
curl -i http://localhost:8090/api/v1/payments/550e8400-e29b-41d4-a716-446655440000
```

Returns `200 OK` with the same body as the creation response. Lookups never call the bank.
A missing payment and a payment owned by another merchant both return the same `404`.

### Try each outcome

The [bank simulator](imposters/bank_simulator.ejs) decides on the last digit of the card number.

| Change to the example | Response | Payment stored |
| --- | --- | --- |
| Odd last digit (1, 3, 5, 7, 9) | `201` · `Authorized` | Yes |
| Even last digit (2, 4, 6, 8), e.g. `2222405343240002` | `201` · `Declined` | Yes |
| Last digit `0`, e.g. `2222405343240000` | `503` · `acquiring_bank_unavailable` | No |
| `"amount": 0` | `400` · `Rejected` | No, and the bank is not called |

A **decline** is the bank's decision. A **rejection** means the gateway refused the request
before contacting the bank:

```json
{
  "status": "Rejected",
  "errors": ["amount must be a positive integer in minor currency units"]
}
```

### Request fields

All fields are required except `reference`. Unknown and duplicate fields are rejected.

| Field | JSON type | Rule |
| --- | --- | --- |
| `card_number` | string | 14–19 digits |
| `expiry_month` | integer | 1–12 |
| `expiry_year` | integer | Four digits. Year and month together must be **after** the current UTC month. |
| `currency` | string | `GBP`, `USD` or `EUR` |
| `amount` | integer | Positive, in minor units (GBP 10.50 = `1050`), 64-bit. Decimals and quoted numbers are rejected. |
| `cvv` | string | 3–4 digits |
| `reference` | string | Optional, up to 50 characters, returned verbatim |

Field rule violations are reported together. Malformed JSON, wrong JSON types, unknown fields and
duplicate fields are rejected as soon as they are found. An unknown field is named in the error
when its name is 1–64 ASCII letters or underscores; otherwise the message is
`Unknown field in payment request`. Field values are never echoed. Other parsing failures return
`Malformed request body`.

```json
{ "status": "Rejected", "errors": ["Unknown field: expiry_mnth"] }
```

### Errors

Validation failures use the `Rejected` shape shown above. A 406 response has an empty body.
All other errors return:

```json
{ "code": "payment_not_found", "message": "Payment with id ... was not found" }
```

| Status | `code` | When | What the merchant should do |
| --- | --- | --- | --- |
| 400 | – (`status: Rejected`) | Invalid payment data, malformed JSON, unknown or duplicate fields, a malformed `Idempotency-Key`, or more than one `Idempotency-Key` header | Fix the request. No key is reserved, so the same key can be reused. |
| 400 | `invalid_payment_id` | The lookup ID is not a UUID | Fix the ID |
| 404 | `payment_not_found` | The current merchant has no payment with this ID | Do not retry |
| 405 / 415 | `invalid_request` | Unsupported method, or the body is not `application/json` | Fix the request |
| 406 | – (empty body) | The `Accept` header does not allow JSON, e.g. `Accept: application/xml` | Accept `application/json` |
| 409 | `idempotency_key_conflict` | The key is still processing, or was used with different payment details | If in progress, retry later with the same key. Otherwise fix the request, or use a new key for a genuinely new payment. |
| 502 | `acquiring_bank_unavailable` | The bank returned a 4xx other than 429, an unreadable response, or the connection failed | The outcome is uncertain. See [Retrying bank failures](#retrying-bank-failures). |
| 503 | `acquiring_bank_unavailable` | The bank returned a 5xx or 429, or no pooled bank connection was free in time | Retry only with the same key. See [Retrying bank failures](#retrying-bank-failures). |
| 503 | `idempotency_capacity_exceeded` | The key store is full even after expired records were removed | Retry later; space returns only as completed and retryable records expire. In-progress and uncertain records never free space. See [Idempotency retention](#idempotency-retention). |
| 504 | `acquiring_bank_unavailable` | Connecting to the bank or waiting for its response timed out | The outcome is uncertain. See [Retrying bank failures](#retrying-bank-failures). |
| 500 | `internal_error` | Unexpected failure, including replaying a key whose payment could not be saved after the bank call | Do not retry with a new key; the shopper may have been charged |

All bank failures share one public code; the detailed cause is logged against the request ID.

Content negotiation is handled by Spring MVC. An `Accept` header that rules out JSON, such as
`application/xml`, is refused with 406 before authorization. A header that excludes JSON with
`q=0` but also allows a wildcard may still match the endpoint and trigger authorization.

#### Retrying bank failures

- **With an `Idempotency-Key`, retry with the same key.** After a connection pool timeout (503)
  the gateway processes the retry, because the request never left the gateway. After any other
  bank failure it returns the original error on every retry, because the outcome is uncertain;
  retrying will not change the result. A merchant cannot tell these two 503 cases apart from the
  response, but the same key avoids a duplicate authorization in both.
- **This protection lasts only while the gateway holds the key's record.** Uncertain records do not
  expire, but all records are lost when the gateway restarts, and another instance does not share
  them. A retry in either situation is treated as a new payment and can authorize again. See
  [Idempotency retention](#idempotency-retention) for how long each record is kept.
- **Without a key, every retry is a new authorization.** After a 502, 503 or 504 the shopper may
  already have been charged, so do not retry automatically.
- **Never switch to a new key** for the same payment; see [Idempotency](#idempotency).
- The demo cannot confirm an uncertain outcome. A production gateway would resolve it through
  reconciliation with the bank; see [Future work](#future-work).

---

## Idempotency

Send an optional `Idempotency-Key` header containing one UUID (case-insensitive) to make retries
safe while this gateway instance holds the key's record (see
[Idempotency retention](#idempotency-retention)). Keys are scoped to the current merchant.
Without a key, every valid `POST` starts a new authorization, and a key cannot be added
retrospectively to protect an earlier unkeyed request. `X-Request-Id` is only for tracing and does
not deduplicate.

```sh
curl -i http://localhost:8090/api/v1/payments \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 5c24f18d-4522-4b07-8f77-c5cc872ccdfb' \
  -d '{"card_number":"2222405343240001","expiry_month":12,"expiry_year":2099,
       "currency":"GBP","amount":1050,"cvv":"012"}'
```

Send it twice: both responses are `201` with the same payment ID and `Location`, and the bank is
called once. Change `amount` to `1051` with the same key and the gateway returns `409`.

Retries must pass validation first. The gateway then compares an HMAC-SHA256 fingerprint of the
card number, expiry, currency, amount and reference. The CVV is not part of the fingerprint.

| Key state | Gateway action | Bank called |
| --- | --- | --- |
| New or expired key, store not full | Reserve it and process the payment | Yes |
| New key, store still full after expired records are removed | `503` `idempotency_capacity_exceeded` | No |
| Same key, different payment details | `409` | No |
| Same key, first request still running | `409` | No |
| Same key, payment completed (approved or declined) | `201` with the original payment | No |
| Same key, previous attempt hit a connection pool timeout | Retry a matching request; different details still return `409` | Yes |
| Same key, any other previous bank failure, or a save failure | Return the original error | No |

A connection pool timeout occurs before the gateway sends the authorization request, so the
gateway marks the key as retryable and keeps the original fingerprint. For every other bank
failure the gateway treats the outcome as uncertain: a 503 or 429 response alone does not
establish whether the bank processed the payment.

**Never switch to a new key to retry an uncertain payment.** The bank may already have authorized
it, and a new key would allow a second charge.

### Idempotency retention

| Record | Retention (default `idempotency.ttl=24h`) |
| --- | --- |
| Completed (authorized or declined) | Expires 24 hours after completion. Replays do not extend it. |
| Retryable (connection pool timeout) | Expires 24 hours after the timeout. A new attempt starts its own window. |
| In progress | Never expires while the attempt is running. |
| Uncertain (bank failure or failed save) | Never expires; the demo has no reconciliation. |

**After expiry, reusing a key can authorize a second payment, even with identical details.** Expiry
removes only the idempotency record; the original payment stays retrievable by its ID. Expired
records are removed lazily, when their key is used again or when a new key needs space. All
merchants share `idempotency.max-entries`, and uncertain records can keep the store full.

---

## Architecture

```mermaid
flowchart TD
    Merchant[Merchant application]
    subgraph Gateway[Payment gateway · Spring Boot · 8090]
        Web[Spring MVC + validation]
        Controller[PaymentController · implements PaymentApi]
        Resolver[MerchantResolver]
        Service[PaymentService]
        Keys[(IdempotencyStore · memory)]
        Store[(PaymentRepository · memory)]
        Port[AcquiringBankClient]
        Adapter[SimulatorBankClient]
        Errors[CommonExceptionHandler]

        Web -->|valid request| Controller
        Web -->|exceptions| Errors
        Controller -->|current merchant| Resolver
        Controller -->|merchant + request| Service
        Service -->|save / look up, ownership checked| Store
        Service -->|reserve / replay merchant key| Keys
        Service -->|new authorization only| Port
        Port -. implemented by .-> Adapter
    end
    Merchant -->|POST / GET| Web
    Adapter -->|POST /payments| Bank[Bank simulator · 8080]
```

Solid arrows are calls; the dashed arrow links the bank interface to its simulator implementation.
`MerchantResolver` supplies the merchant for every request from configuration; the controller
passes it to the service, which uses it for payment ownership and idempotency key scoping.

<details>
<summary>Sequence of a keyed payment and a later lookup</summary>

```mermaid
sequenceDiagram
    participant M as Merchant
    participant A as Gateway API
    participant MR as MerchantResolver
    participant S as PaymentService
    participant I as IdempotencyStore
    participant B as Bank simulator
    participant R as PaymentRepository

    M->>A: POST /api/v1/payments + Idempotency-Key
    A->>A: Parse and validate
    alt Invalid
        A-->>M: 400 Rejected
    else Valid
        A->>MR: Current merchant
        MR-->>A: merchant ID
        A->>S: Process payment for merchant
        S->>I: Check expiry, then reserve (merchant, key) or inspect previous attempt
        alt New key and store full
            A-->>M: 503 idempotency_capacity_exceeded
        else Different details or in progress
            A-->>M: 409
        else Completed before
            A-->>M: 201 with original payment
        else Uncertain before
            A-->>M: original error
        else New or retryable
            S->>B: POST /payments
            alt HTTP 200 with a decision
                S->>R: Save payment (last four digits only)
                S->>I: Record completed response
                A-->>M: 201 + Location
            else Bank failure
                S->>I: Mark retryable (pool timeout) or uncertain
                A-->>M: 502, 503 or 504
            end
        end
    end

    opt Retrieve the payment later
        M->>A: GET /api/v1/payments/{id} (the Location path)
        alt Not a UUID
            A-->>M: 400 invalid_payment_id
        else Valid UUID
            A->>MR: Current merchant
            MR-->>A: merchant ID
            A->>S: Get payment for merchant
            S->>R: Find by ID
            R-->>S: Payment or nothing
            Note over S,R: The bank is never called for a lookup
            alt Found and owned by this merchant
                A-->>M: 200 with the stored payment
            else Missing or owned by another merchant
                A-->>M: 404 payment_not_found
            end
        end
    end
```

</details>

---

## Design decisions

### API

- **Declines return 201.** A decline is a valid, stored outcome of a well-formed request. The
  business result is in `status`; HTTP status codes only say whether the request succeeded.
- **Rejections never reach the bank.** No payment or idempotency record is created for an invalid
  request. Bean Validation reports all field violations together; parsing errors stop at the
  first problem.
- **One response shape** for creation and lookup, so merchants can compare them directly.
- **A root-relative `Location`.** The gateway returns `/api/v1/payments/{id}` rather than an
  absolute URL, so it never depends on the `Host` or forwarded headers it receives behind a proxy.
  HTTP allows a relative reference, which clients resolve against the request URL.
- **The API contract lives in an interface.** `PaymentApi` holds the routes, OpenAPI annotations
  and `BASE_PATH`; `PaymentController` only resolves the merchant and delegates to the service.
- **Stable error codes.** Merchants branch on `code`, never on `message`. Messages contain no
  hostnames, class names or card data.
- **5xx codes say where the failure happened.** 502 and 504 mean the bank call failed or timed
  out. 503 means the request cannot be served right now: the bank is unavailable or rate limiting,
  no pooled bank connection was free, or the gateway's idempotency store is full; `code` tells the
  store case apart. 500 covers unexpected gateway failures, including a payment that could not be
  saved after the bank call and later replays of that key.
- **snake_case JSON and `/api/v1`**, matching the simulator and the brief while leaving room for
  incompatible changes.

### Merchant scoping

- **The merchant comes from the gateway, never from the request.** `MerchantResolver` returns the
  configured `gateway.merchant-id` and is the single place to replace with authenticated identity.
  The controller passes the merchant to the service explicitly, keeping the service independent of
  any security framework.
- **Ownership is enforced on lookup.** Another merchant's payment returns `404`, so its existence
  is not disclosed.
- **Idempotency keys are `(merchant, key)` pairs**, so two merchants can use the same UUID safely.
- **The merchant ID is not a metric tag**, keeping metric cardinality bounded.

### Validation

- **Field rules use Jakarta Validation; the expiry rule is one class-level constraint.** It skips
  missing or out-of-range values so that each problem is reported once.
- **Expiry must be after the current month.** The brief asks for a date "in the future", and the
  gateway applies the stricter reading in which the current month does not count. Real cards are
  usually valid until the end of their expiry month; accepting it is a one-line change.
- **UTC and an injected `Clock`** give one deterministic answer regardless of server location and
  make month boundaries testable.
- **Strict JSON.** The gateway binds a request only when its meaning is unambiguous:
  - *Quoted numbers* such as `"1050"` are rejected (scalar coercion disabled), and *decimals* such
    as `10.5` are rejected rather than truncated (`accept-float-as-int=false`).
  - *Card numbers and CVVs must be JSON strings*, enforced by a custom deserializer because Jackson
    converts numbers to strings even with coercion disabled. A JSON number cannot carry leading
    zeros, and 16–19 digit numbers exceed the exact integer range of many clients, such as
    JavaScript.
  - *Duplicate fields* are rejected because they are ambiguous: Jackson would keep the last value,
    while a proxy or log processor might read the first, so different components could see
    different amounts.
  - *Trailing content* after the JSON object is rejected, so the body is exactly one object.
  - *Unknown fields* are rejected so that a typo such as `expiry_mnth` fails loudly instead of being
    ignored. The trade-off is weaker forward compatibility for merchants. A field name is echoed
    only when it contains letters and underscores, so card numbers or control characters in a field
    name never reach the response or the logs.
- **Three currencies with two decimal places.** The brief allows at most three. GBP, USD and EUR
  all use hundredths, so `amount` means the same thing for each. JPY or KWD would need
  currency-aware amount handling.
- **64-bit integer amounts** avoid floating-point rounding and leave headroom for aggregation.

### Card data

- **Sensitive data stops at the domain boundary.** The full card number and CVV exist only in the
  incoming request and the outgoing bank request. The stored `Payment` keeps the last four digits.
- **The CVV is never stored, hashed or returned.**
- **Allow-listed logging.** Classes holding card data build `toString` from an explicit list of
  safe fields and print the card number as `****1234`; new fields are excluded by default.

### Bank integration

- **The service depends on an interface.** `PaymentService` calls `AcquiringBankClient` with
  bank-neutral types. The simulator's wire format (`expiry_date` as `MM/yyyy`) lives only in the
  `simulator` package.
- **Only an explicit decision counts.** A result is accepted only from HTTP 200 with a JSON
  boolean `authorized`; an approval also needs an authorization code. Anything else is an error,
  never a decline.
- **No automatic retries or redirects.** The HTTP client never resends an authorization, because
  resending after a read timeout could charge the shopper twice.

### Idempotency

- **Why it exists.** It is not in the brief, but a merchant whose request times out cannot tell
  whether the shopper was charged. The header is optional, so without it the gateway behaves
  exactly as the brief describes.
- **Uncertain outcomes are not retried.** Only a connection pool timeout proves that the request
  never left the gateway, so only that case allows another authorization with the same key and
  the same fingerprint. Every other failure blocks the key, trading availability for protection
  against double charges.
- **Keyed fingerprint.** An HMAC prevents the stored fingerprint from being reversed into a card
  number; the CVV is excluded because it must not be retained in any form.
- **Atomic reservation, bank call outside the lock.** Two simultaneous requests with one key
  cannot both reach the bank, and a slow authorization does not block other keys.
- **Retention protects unresolved attempts.** Completed and retryable records expire after a fixed
  window so the store does not fill up permanently. In-progress and uncertain records never expire,
  because releasing them could allow a duplicate authorization.

### Observability

- **Request IDs.** A valid incoming `X-Request-Id` is reused, otherwise one is generated. It is
  added to every log line and returned in the response. Unsafe values are replaced to prevent log
  injection.
- **Bounded business metrics.** `payments.processed`, `payments.retrieved` and
  `payments.idempotency` use tag values from fixed enums, registered at start-up so dashboards
  show zero rather than a missing series.

---

## Tests and static analysis

```sh
./gradlew clean build   # tests, coverage and static analysis (JDK 17)
```

The suite covers validation, payment processing, bank integration, idempotency and concurrent
requests, using unit, MockMvc and HTTP integration tests. It runs without Docker.

- `PaymentGatewayIntegrationTest` starts the gateway and a local bank stub on random ports, sends
  real HTTP requests and counts bank calls to detect duplicate authorizations.
- Bank client tests cover every failure classification, including timeouts and the absence of
  automatic retries.
- Service and idempotency tests cover concurrent requests, fingerprint conflicts, error replay and
  storage failures after an approval.

Reports are written to `build/reports/` (`tests`, `jacoco`, `checkstyle`, `pmd`, `spotbugs`).
Checkstyle enforces two-space indentation, 100-character lines, imports, naming and braces.
PMD runs the Error Prone and Best Practices rules, and SpotBugs runs with FindSecBugs.
Static analysis findings do not fail the build; compilation errors and failing tests do.

---

## Configuration and observability

Defaults live in [`application.properties`](src/main/resources/application.properties) and can be
overridden with environment variables, for example `BANK_URL=http://localhost:8081 ./gradlew bootRun`.

| Property | Default | Purpose |
| --- | --- | --- |
| `bank.url` | `http://localhost:8080` | Bank base URL |
| `bank.http.connection-request-timeout` | `2s` | Wait for a pooled connection |
| `bank.http.connect-timeout` | `3s` | Establish a connection |
| `bank.http.read-timeout` | `10s` | Wait for response data |
| `bank.http.max-connections` | `50` | Pool size |
| `bank.http.max-connections-per-route` | `20` | Per-route limit |
| `idempotency.max-entries` | `10000` | Maximum keys per instance, shared by all merchants |
| `idempotency.ttl` | `24h` | Retention for completed and retryable records, e.g. `30m`, `12h` |
| `gateway.merchant-id` | `demo-merchant` | Merchant assigned to every request until authentication exists |

The three timeouts apply to separate stages of a bank call; there is no single end-to-end
deadline. Compose host ports can be changed with `GATEWAY_PORT`, `BANK_PORT`, `BANK_ADMIN_PORT`,
`PROMETHEUS_PORT` and `GRAFANA_PORT`.

**Logs.** Find all entries for a request by the `X-Request-Id` returned in the response, in
`logs/payment-gateway.log` (host) or `/app/logs/payment-gateway.log` (container).

**Metrics.** Available at `/actuator/metrics` and `/actuator/prometheus`:

| Metric | Tags |
| --- | --- |
| `payments.processed` | `outcome`: `Authorized`, `Declined`, `Rejected`, `BankError` |
| `payments.retrieved` | `result`: `Found`, `NotFound` |
| `payments.idempotency` | `result=Hit` (`reason`: `Completed`, `Unknown`) or `result=Conflict` (`reason`: `InProgress`, `PayloadMismatch`) |
| `http.server.requests`, `http.client.requests` | Recorded automatically; bank latency histograms are enabled |

**Optional monitoring.** Start Prometheus and a pre-provisioned Grafana dashboard with the
Compose gateway:

```sh
docker compose --profile monitoring up --build -d --wait
```

Then open the [Payment Gateway dashboard](http://localhost:3000/d/payment-gateway/payment-gateway)
(anonymous, read-only) or [Prometheus targets](http://localhost:9090/targets). For a gateway
started with Gradle, add the override file and start only the monitoring services:

```sh
docker compose -f docker-compose.yml -f observability/docker-compose.yml \
  --profile monitoring up -d --wait prometheus grafana
```

---

## Known limitations

This is a single-instance demo. Each limitation below is deliberate; [Future work](#future-work)
describes the direction for production.

| Area | Limitation | Consequence |
| --- | --- | --- |
| Idempotency retention | Uncertain and in-progress records never expire, and capacity is shared by all merchants. | Many unresolved attempts, or one busy merchant, can fill the store so new keyed requests return 503. |
| Key reuse after expiry | A key that has expired is treated as new. | A retry more than 24 hours later can authorize a second payment. |
| Idempotency scope | Records and the HMAC key live in one process. | Retries after a restart or on another instance are not deduplicated. |
| Retry decisions | Only a connection pool timeout is treated as safe to retry. Failures to establish a connection also mean nothing was sent, but are treated as uncertain. | Some safe retries are refused, and merchants cannot tell them apart from uncertain outcomes. |
| Approval then save failure | The bank call and the save are not atomic. | The shopper may be charged with no payment record; retries with the key return 500. |
| Uncertain outcomes | Nothing reconciles them with the bank. | The merchant cannot learn whether the shopper was charged. |
| Content negotiation | A JSON `q=0` exclusion combined with a wildcard can still match the endpoint. | Such a request is authorized and receives a JSON response. |
| Type errors | Wrong JSON types return the generic `Malformed request body`. | The merchant is not told which field had the wrong type. |
| Merchant identity | Every request is attributed to one configured merchant; there is no authentication. | Ownership checks and key scoping exist, but any caller acts as that merchant. |
| Storage | Payments are in memory. | All data is lost on restart. |
| Transport | Plain HTTP. | Card data is unencrypted outside localhost. |
| Expiry time zone | Expiry is evaluated in UTC. | Near month ends, the result can differ from the cardholder's local date. |
| Lookup IDs | Spring accepts some non-canonical UUID forms such as `1-2-3-4-5`. | They return 404 instead of 400. |
| Async logging context | The request ID is thread-local (MDC). | It would be lost if asynchronous processing were added. |

---

## Future work

The next steps, roughly in priority order. Technology choices are examples, not commitments.

| Area | Proposed improvement |
| --- | --- |
| **Authentication** | Authenticate each merchant with an API key or OAuth 2.0 client credentials, and replace `MerchantResolver` with a resolver backed by those credentials. Ownership checks and key scoping already use the resolved merchant. |
| **Authorization** | Scoped credentials (for example create-only versus read-only) and an operator role for support tooling. Record the merchant in audit logs, but keep metric labels bounded. |
| **Rate limiting** | Per-merchant limits on payment creation returning `429` with `Retry-After`, shared across instances, plus a cap on concurrent calls to each acquirer to protect its connection pool. |
| **Relational persistence** | Store payments and idempotency records in PostgreSQL, with a unique constraint on `(merchant_id, idempotency_key)`. Persist a pending payment and its bank correlation ID **before** authorization, so a failed final update leaves a durable record for recovery and reconciliation. Never store the full card number or CVV. |
| **Idempotency across instances** | Share records between instances with the same retention rules, plus per-merchant quotas so one merchant cannot fill the store. |
| **Reconciliation** | Resolve uncertain outcomes with bank status queries or settlement records, and refine retry decisions using each acquirer's documented guarantees. |
| **Asynchronous events and webhooks** | Record payment events in the same transaction as the payment (transactional outbox), publish them to a message broker, and deliver signed webhooks with retries, backoff, a dead-letter queue and event IDs for deduplication. |
| **Acquirer routing** | Choose among several `AcquiringBankClient` implementations by currency, card scheme, cost and health, with a circuit breaker per acquirer. Fail over only when the first acquirer's contract guarantees that the request was not processed. |
| **Resilience and security** | End-to-end authorization deadlines, TLS, managed secrets, tokenized card data and distributed tracing. |

---

## Changes from the template

- Endpoints moved from `/payment/{id}` to `/api/v1/payments` and `/api/v1/payments/{id}`; JSON uses
  snake_case.
- Duplicate response classes and `EventProcessingException` were replaced by `PaymentResponse`,
  `RejectedResponse`, `ErrorResponse` and specific exceptions.
- `docker-compose.yml` now also builds the gateway and defines optional Prometheus and Grafana
  services. Ports bind to `127.0.0.1`, and the simulator has a health check.
- The simulator configuration in [`imposters/`](imposters/bank_simulator.ejs) is **unchanged**.
- Spring Boot stays on the template's version (3.1.5) to keep the setup identical to the brief,
  although that line is no longer supported upstream.