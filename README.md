# Payment Gateway

A Java 17 and Spring Boot service for the [Checkout.com payment gateway assessment](https://github.com/cko-recruitment/#assessment).
Merchants can submit a card payment and retrieve the bank's decision by payment ID.
The gateway validates each request before contacting the supplied bank simulator.

**Use synthetic card data only.** This local demo keeps payments in memory and assumes a single
merchant. Restarting the application clears all payments and idempotency records.
Use only non-sensitive order identifiers in the optional `reference` field. Both endpoints
return its value unchanged.

## Run locally

Run commands from the repository root. Use Docker with a recent Compose version
that supports health-based dependencies. If your installation provides the standalone
command, replace `docker compose` with `docker-compose`. Choose one of the two options
below so that only one gateway binds port 8090.

### Option A · Docker Compose

No local JDK or Gradle installation is required. The first build downloads the Java
images, Gradle distribution and dependencies. Start both services with

```sh
docker compose up --build
```

The default stack starts only the gateway and simulator. To include Prometheus and Grafana,
use `docker compose --profile monitoring up --build` instead. See
[optional local monitoring](#optional-local-monitoring) for verification and shutdown.

The [Dockerfile](Dockerfile) builds the executable JAR with the Java 17 JDK and runs it
as a non-root user in a Java 17 JRE image. The [Compose configuration](docker-compose.yml)
waits for Mountebank to register the bank on port 8080 before starting the gateway.
Inside Compose, `BANK_URL=http://bank-simulator:8080` uses the bank's network alias.
The hyphen keeps the hostname valid for Java URI parsing while the Compose service
name remains `bank_simulator`.

In a second terminal, wait for both services to show `healthy` and check readiness.
For a detached start, use `docker compose up --build -d --wait` instead.

```sh
docker compose ps
curl -fsS http://localhost:8090/actuator/health/readiness
docker compose logs --tail=100 payment_gateway
```

The readiness endpoint reports gateway availability. It does not send a payment to the
bank. Use the examples below to verify the complete authorization flow.

### Option B · Local Java development

Install JDK 17 and use the included Gradle wrapper. Start only the bank container,
then run the gateway on the host with its default bank URL of `http://localhost:8080`.

```sh
docker compose up -d --wait bank_simulator
./gradlew bootRun
```

### Endpoints and shutdown

Open [Swagger UI](http://localhost:8090/swagger-ui/index.html) or inspect the
[OpenAPI document](http://localhost:8090/v3/api-docs). The gateway listens on **8090**.
The simulator exposes **8080** for payments and **2525** for Mountebank administration.
Compose publishes all three ports on the host loopback interface only. Use the simulator
only in a trusted development environment because its configuration enables injection.

If a port is occupied, set `GATEWAY_PORT`, `BANK_PORT` or `BANK_ADMIN_PORT` in your shell
before starting Compose. These settings change only the published host ports. For example,
`GATEWAY_PORT=18090 docker compose up --build` makes the containerized gateway available
on port 18090. For Option B with a custom bank port, also set `BANK_URL` for Gradle.

Stop the foreground process with Ctrl+C, then remove the Compose services and network.

```sh
docker compose down
```

Restarting or recreating the gateway clears its in-memory data. Container log files
are also discarded when the container is removed.

## Create and retrieve a payment

### POST /api/v1/payments

Both payment endpoints return JSON. Omit `Accept` or allow `application/json`.
Spring MVC handles content negotiation. An XML-only request (`Accept: application/xml`)
receives an empty 406 response before authorization and leaves the idempotency key
available for a corrected request. An explicit `q=0` exclusion for JSON may still
match the payment endpoint and trigger authorization.

This example requests GBP 10.50. The leading zeros in the CVV and card suffix are significant.

```sh
curl -i -sS http://localhost:8090/api/v1/payments \
  -H 'Content-Type: application/json' \
  -H 'Accept: application/json' \
  -H 'X-Request-Id: demo-001' \
  -d '{
    "card_number": "2222405343240001",
    "expiry_month": 12,
    "expiry_year": 2099,
    "currency": "GBP",
    "amount": 1050,
    "cvv": "012"
  }'
```

Both approvals and declines create a payment. The gateway returns **201 Created** and a
root-relative `Location` header. The header and response body share the same payment ID.

```http
Location: /api/v1/payments/550e8400-e29b-41d4-a716-446655440000
```

```json
{
  "id": "550e8400-e29b-41d4-a716-446655440000",
  "status": "Authorized",
  "card_number_last_four": "0001",
  "expiry_month": 12,
  "expiry_year": 2099,
  "currency": "GBP",
  "amount": 1050
}
```

### GET /api/v1/payments/{id}

Resolve **Location** against the original POST URL. For curl, copy the returned path
into the variable below and use the same scheme, host and port as the POST.
The example UUID is illustrative. The gateway assumes the API is exposed at
`/api/v1/payments` without an additional proxy or application path prefix.
A successful lookup returns **200 OK** with the same payment details and makes no bank call.

```sh
location='/api/v1/payments/550e8400-e29b-41d4-a716-446655440000'
curl -i -sS -H 'Accept: application/json' "http://localhost:8090${location}"
```

Use the UUID exactly as returned. Missing payments and payments owned by another
merchant return the same 404 response. Spring also accepts
some abbreviated UUIDs, so `1-2-3-4-5` can resolve to a lookup and return 404 instead of 400.

### Try each outcome

Change one field in the POST example and compare the result. The
[bank simulator](imposters/bank_simulator.ejs) uses the final card digit to make its decision.

| Change | Gateway response | Stored payment |
| --- | --- | --- |
| Keep the odd ending (1, 3, 5, 7, 9) | 201 · `Authorized` | Yes |
| Use `2222405343240002` (2, 4, 6, 8) | 201 · `Declined` | Yes |
| Use `2222405343240000` | 503 · `acquiring_bank_unavailable` | No |
| Set `amount` to `0` | 400 · `Rejected` | No bank call or payment |

A decline is a bank decision. A rejection means the gateway stopped the request before authorization.
For example, a zero amount produces this response.

```json
{
  "status": "Rejected",
  "errors": ["amount must be a positive integer in minor currency units"]
}
```

## Request contract

Send one JSON object with unique field names. All fields below are required except `reference`.
The gateway rejects unknown fields before contacting the bank. It reports the first
unknown name if it contains only ASCII letters and underscores (1–64 characters).
Otherwise the error is `Unknown field in payment request`. Field values are never echoed
in this error.

```json
{"status":"Rejected","errors":["Unknown field: expiry_mnth"]}
```

| Field | JSON type | Rule |
| --- | --- | --- |
| `card_number` | String | 14–19 ASCII digits |
| `expiry_month` | Integer | 1–12 |
| `expiry_year` | Integer | Four digits. The combined year and month must be strictly after the current UTC month. |
| `currency` | String | `GBP`, `USD` or `EUR` |
| `amount` | Integer | Positive minor units within the signed 64-bit range. Decimal and quoted amounts are rejected. |
| `cvv` | String | 3 or 4 ASCII digits |
| `reference` | String | Optional merchant reference, up to 50 characters. Stored and returned verbatim. |

**Keep sensitive data out of `reference`.** The gateway does not redact this field.
For example, copying a full card number into this field exposes it in both the POST
and GET responses even though `card_number_last_four` itself contains only four digits.

### Errors

The [OpenAPI document](http://localhost:8090/v3/api-docs) describes the response
schemas. POST returns 201 with `Location` for both approvals and declines, including
replays. GET returns 200 for a stored payment. A POST validation failure uses
`RejectedResponse`, while an invalid GET identifier uses `ErrorResponse`.

| HTTP status | Meaning |
| --- | --- |
| 400 | Invalid payment data returns `Rejected` with an `errors` array. Malformed or repeated idempotency keys also return `Rejected`. An unparseable lookup ID returns `invalid_payment_id`. |
| 404 | No payment with this ID belongs to the current merchant (`payment_not_found`). |
| 405 | Unsupported method. See the `Allow` response header. |
| 406 | The client does not accept JSON. The response body is empty. |
| 409 | The key is already processing a payment or the payment details differ (`idempotency_key_conflict`). |
| 415 | The payment request body requires `Content-Type: application/json`. |
| 502 | The bank rejected the gateway request, returned an invalid response, or communication failed. |
| 503 | The bank is unavailable or rate limited, or the connection pool wait timed out. A full key store returns `idempotency_capacity_exceeded`. |
| 504 | Connecting to the bank or reading its response timed out. |
| 500 | Unexpected gateway failure (`internal_error`). |

Bank failures share a public error code. Internal failure categories stay in the gateway logs.

```json
{
  "code": "acquiring_bank_unavailable",
  "message": "The payment outcome could not be confirmed."
}
```

## Idempotency and retries

The optional `Idempotency-Key` header identifies one payment intent. Send a single UUID
in `8-4-4-4-12` hexadecimal format. Uppercase and lowercase forms identify the same key.
Without this header each valid POST starts an independent authorization.
`X-Request-Id` is for tracing and does not deduplicate payments.

To try a replay, run this example twice against the same running gateway. Both responses
should have status 201, the same payment ID and the same `Location`. Then change only
`amount` to `1051` and expect 409. Use a fresh key for a separate payment.

```sh
curl -i -sS http://localhost:8090/api/v1/payments \
  -H 'Content-Type: application/json' \
  -H 'Idempotency-Key: 5c24f18d-4522-4b07-8f77-c5cc872ccdfb' \
  -d '{"card_number":"2222405343240001","expiry_month":12,"expiry_year":2099,
       "currency":"GBP","amount":1050,"cvv":"012"}'
```

Every retry must pass validation. The gateway compares an HMAC-SHA256 fingerprint of
the card number, expiry month and year, currency, amount and optional reference.
Within the retention window, changing only the CVV still replays a completed decision,
including a decline. Keys are scoped to the current merchant.

| Key and request state | Gateway action | New bank call |
| --- | --- | --- |
| New or expired key with available capacity | Reserve the key and process the payment | Yes |
| Different fingerprint for a known key | Return 409 | No |
| Matching payment in progress | Return 409 immediately | No |
| Matching completed payment | Return 201 with the original decision and ID | No |
| Previous connection pool timeout | Allow one matching request to try again | Yes |
| Previous outcome uncertain | Return the corresponding error | No |
| New key at capacity after expired records are removed | Return 503 and keep protected records | No |

**Do not switch keys to retry an uncertain payment.** The bank may already have
authorized it. A connection pool timeout occurs before the request is sent. Other
bank errors, including the simulator's 503 for cards ending in zero, block another
authorization with that key. A 503 alone does not tell the merchant which case occurred.

### Idempotency retention

**After expiry, reusing a key can authorize a second payment**, even with identical
details. Expiry removes only the idempotency record. The original payment remains
available through its payment ID while the instance is running.

| State | Retention |
| --- | --- |
| Completed (authorized or declined) | 24 hours by default from completion. Replays do not extend the window. |
| Retryable (connection pool timeout) | The fingerprint is retained for the same period from the timeout. A new attempt starts its own window when it finishes. |
| In progress | Protected until the attempt finishes, even if it runs longer than the TTL. |
| Unknown (including a failed save after authorization) | Never expires automatically. The demo has no reconciliation process. |

The store checks the requested key before comparing fingerprints. At the exact expiry
time the key becomes available for a new payment. When a new key needs space, the
store removes all expired records before checking capacity again. No background task
runs. Idle expired entries can remain in memory until one of these checks.

All merchants share the instance limit. If no space can be reclaimed, new keys receive
503 (`idempotency_capacity_exceeded`). Unresolved attempts can keep the store full.
Restarting the process or routing a retry to another instance loses idempotency protection.

## Architecture

The gateway uses the same service and in-memory repository for creation and lookup.
Only creation calls the bank. The dashed arrow identifies the simulator implementation
of the bank interface.

```mermaid
flowchart TD
    Merchant[Merchant application]
    subgraph Gateway[Payment gateway · Spring Boot · 8090]
        Web[Spring MVC and request validation]
        Controller[PaymentController]
        Service[PaymentService]
        Fingerprint[PaymentFingerprint]
        Keys[(IdempotencyStore in memory)]
        Store[(PaymentRepository in memory)]
        Port[AcquiringBankClient]
        Adapter[SimulatorBankClient]
        Errors[CommonExceptionHandler]

        Web -->|Valid request| Controller
        Web -->|Exceptions| Errors
        Controller --> Service
        Service -->|Save or look up by UUID| Store
        Service -->|Fingerprint keyed requests| Fingerprint
        Service -->|Reserve or replay| Keys
        Service -->|New authorization only| Port
        Adapter -. implements .-> Port
    end
    Merchant -->|POST or GET| Web
    Adapter -->|POST /payments| Bank[Bank simulator · 8080]
```

## Payment sequence

The sequence shows the possible outcomes of a keyed payment or retry. A request without a key
skips the idempotency store and follows the authorization path directly.

```mermaid
sequenceDiagram
    participant M as Merchant
    participant A as Gateway API
    participant S as PaymentService
    participant I as IdempotencyStore
    participant B as Bank simulator
    participant R as PaymentRepository

    M->>A: POST /api/v1/payments with valid key
    A->>A: Parse JSON and validate payment
    alt Invalid payment data
        A-->>M: 400 Rejected
    else Valid payment data
        A->>S: Process payment
        S->>S: Compute fingerprint
        S->>I: Check expiry and reserve key or inspect previous attempt
        alt Mismatch or payment in progress
            I-->>S: Conflict
            S-->>A: Key conflict
            A-->>M: 409 Conflict
        else New key at capacity after expired entries are removed
            I-->>S: Capacity exceeded
            S-->>A: Cannot reserve key
            A-->>M: 503 Service Unavailable
        else Matching completed payment
            I-->>S: Stored decision
            S-->>A: Original payment ID and details
            A-->>M: 201 Created with original resource URL
        else Matching uncertain outcome
            I-->>S: Replay error
            S-->>A: Previous failure
            A-->>M: Corresponding 5xx response
        else New or retryable payment
            I-->>S: Run payment operation
            S->>B: POST /payments via SimulatorBankClient
            alt Valid approval or decline
                B-->>S: HTTP 200 with bank decision
                S->>R: Save payment with new UUID and last four digits
                S->>I: Record completed response
                S-->>A: Payment details
                A-->>M: 201 Created with Location
            else Bank call fails
                S->>I: Mark pool timeout retryable or outcome unknown
                S-->>A: Bank error
                A-->>M: 502, 503 or 504
            end
        end
    end
    opt Merchant has a payment ID
        M->>A: GET the Location path on the same gateway
        A->>S: Look up payment by UUID
        S->>R: Find payment
        R-->>S: Stored payment or no match
        S-->>A: Payment or lookup error
        A-->>M: 200 OK or 404 Not Found
    end
```

## Design and assumptions

- **Validation.** Spring MVC and Jakarta Validation check input before the service calls the bank.
  An injected UTC clock makes month boundaries reproducible in tests. Integer minor units avoid
  rounding errors. The gateway requires a positive amount, a four-digit year and one
  of three currencies. These choices narrow the inputs accepted by the demo.
- **Bank integration.** `PaymentService` depends on `AcquiringBankClient`. The simulator adapter
  formats expiry as `MM/yyyy` and posts to `/payments`. It accepts a decision only with HTTP 200
  and a JSON boolean. Approval also requires a nonblank authorization code. Automatic HTTP retries
  and redirects are disabled to avoid replaying authorization requests.
- **Storage.** After a bank decision, the service assigns a UUID and saves the payment in a
  process-local `ConcurrentHashMap`. The card number field contributes only its last four digits
  to the record. The CVV is used for authorization and omitted from the payment record.
- **Scope.** The demo resolves one merchant from `gateway.merchant-id` (default `demo-merchant`).
  Payment lookups and idempotency keys are scoped to that merchant. The demo does not
  authenticate callers. A production design would need authenticated merchant identities, durable
  idempotency and reconciliation of uncertain bank outcomes before retrying.

## Tests and coverage

```sh
./gradlew test
./gradlew build
```

The image build uses `bootJar` only. Run `./gradlew clean build` with JDK 17 for
the full test suite, coverage and static analysis before submitting changes.
The automated suite runs without Docker. The build also produces an executable Spring Boot
JAR under `build/libs/`. To run just the HTTP integration tests, use

```sh
./gradlew test --tests '*PaymentGatewayIntegrationTest'
```

[PaymentGatewayIntegrationTest](src/test/java/com/checkout/payment/gateway/integration/PaymentGatewayIntegrationTest.java)
starts the gateway and a local bank stub on random ports. It sends real HTTP requests
through the controller, service, bank client and in-memory stores. It checks the outbound
bank payload, approval and decline responses, lookup via Location, validation, conflicts
and error replay. It counts bank requests to detect duplicate authorizations.

Service tests cover concurrency and storage failures after approval. Separate bank client
tests exercise timeouts and retry behavior. Use the manual examples above to verify
the supplied Docker simulator itself.

| Report | Local path after running tests |
| --- | --- |
| JUnit | `build/reports/tests/test/index.html` |
| JaCoCo HTML | `build/reports/jacoco/test/html/index.html` |
| JaCoCo XML | `build/reports/jacoco/test/jacocoTestReport.xml` |

### Static analysis

With JDK 17, run `./gradlew build` or `./gradlew check` to include static analysis.
Gradle reuses up-to-date results. To rerun only the scans and their prerequisites, use

```sh
./gradlew checkstyleMain checkstyleTest pmdMain pmdTest spotbugsMain spotbugsTest --rerun-tasks
```

Run `./gradlew checkstyleMain checkstyleTest` for style checks alone.
The [Checkstyle rules](config/checkstyle/checkstyle.xml) cover two-space indentation,
100-character lines, imports, naming, braces and whitespace.
PMD checks Java source against the Error Prone and Best Practices rules.
SpotBugs checks compiled classes with FindSecBugs enabled. Security findings appear
in the same SpotBugs reports. No separate FindSecBugs task is needed.

| Scope | HTML | XML |
| --- | --- | --- |
| Checkstyle application | `build/reports/checkstyle/main.html` | `build/reports/checkstyle/main.xml` |
| Checkstyle tests | `build/reports/checkstyle/test.html` | `build/reports/checkstyle/test.xml` |
| PMD application | `build/reports/pmd/main.html` | `build/reports/pmd/main.xml` |
| PMD tests | `build/reports/pmd/test.html` | `build/reports/pmd/test.xml` |
| SpotBugs + FindSecBugs application | `build/reports/spotbugs/main.html` | `build/reports/spotbugs/main.xml` |
| SpotBugs + FindSecBugs tests | `build/reports/spotbugs/test.html` | `build/reports/spotbugs/test.xml` |

Static analysis findings do not fail the build. Review the generated reports for
code quality and security issues. Compilation errors and failing tests still fail the build.

## Configuration and diagnostics

Bank and idempotency defaults are in [application.properties](src/main/resources/application.properties).
To override the retention window locally, run `IDEMPOTENCY_TTL=12h ./gradlew bootRun`.
To use another simulator, run `BANK_URL=http://localhost:8081 ./gradlew bootRun`.

| Property | Default | Purpose |
| --- | --- | --- |
| `idempotency.max-entries` | `10000` | Maximum number of distinct keys per instance. Must be positive. |
| `idempotency.ttl` | `24h` | Positive retention duration for completed and retryable attempts, for example `30m` or `12h`. |
| `bank.url` | `http://localhost:8080` | Simulator base URL |
| `bank.http.connection-request-timeout` | `2s` | Wait for a pooled connection |
| `bank.http.connect-timeout` | `3s` | Establish a connection |
| `bank.http.read-timeout` | `10s` | Wait for bank response data |
| `bank.http.max-connections` | `50` | Total pool capacity |
| `bank.http.max-connections-per-route` | `20` | Per-route connection limit |

Timeouts must be at least 1 ms and pool limits must be positive. The three timeouts apply to
individual stages of the call. They do not impose a single end-to-end deadline.

Use the response's `X-Request-Id` to find related log entries in `logs/payment-gateway.log`
on the host or `/app/logs/payment-gateway.log` in the gateway container.
The gateway reuses a valid incoming ID or generates one. Micrometer tracks `payments.processed`
by outcome and `payments.retrieved` by lookup result. The `payments.idempotency` counter
uses `result=Hit` for replayed decisions (`reason=Completed`) and replayed errors
(`reason=Unknown`), and `result=Conflict` for `InProgress` or `PayloadMismatch`.
New authorizations and retries after a pool timeout increment neither category. Inspect the
[metrics](http://localhost:8090/actuator/metrics) or the
[Prometheus endpoint](http://localhost:8090/actuator/prometheus).

### Optional local monitoring

The root Compose file defines Prometheus and Grafana under the `monitoring` profile.
Run these commands from the repository root. For a fresh start with all four services,
or to add monitoring to the running Compose gateway, use

```sh
docker compose --profile monitoring up --build -d --wait
docker compose --profile monitoring ps
```

[Prometheus](http://localhost:9090/targets) scrapes
`http://payment-gateway:8090/actuator/prometheus` every 15 seconds on the Compose
network. Wait for the first scrape and check that the `payment-gateway` target is UP.
[Grafana](http://localhost:3000) automatically loads the
[Prometheus data source](observability/datasources.yml) at `http://prometheus:9090`.
Open the preconfigured [Payment Gateway dashboard](http://localhost:3000/d/payment-gateway/payment-gateway)
or select **Dashboards → Payment Gateway** in Grafana. Anonymous access is read-only.
To change the panels, edit the [dashboard JSON](observability/dashboards/payment-gateway.json).
Grafana checks for changes every 30 seconds.

The dashboard refreshes every 15 seconds. Payment totals count events since gateway
startup. The approval rate divides authorized payments by authorized plus declined
payments. Run the payment examples after the first scrape and wait for the next
scrape to see traffic and latency. Rate and latency panels use a five-minute window.

Both monitoring ports bind to host loopback. Set `PROMETHEUS_PORT` and `GRAFANA_PORT`
to override the defaults of 9090 and 3000. If the previous standalone monitoring
project is running, stop its services first or use alternate ports. For example,

```sh
PROMETHEUS_PORT=19090 GRAFANA_PORT=13000 docker compose --profile monitoring up -d --wait
```

Starting the default stack again does not stop existing monitoring containers.
To stop only monitoring while keeping payments available, run

```sh
docker compose --profile monitoring stop grafana prometheus
```

To remove the entire stack, including monitoring, run

```sh
docker compose --profile monitoring down
```

#### Monitoring a gateway running with Gradle

For Option B, start the local gateway first. The former standalone monitoring file
is now an override. Merge it with the root file and target only the monitoring services
so that a second gateway does not start. The override selects
[the host scrape target](observability/prometheus.yml) at `host.docker.internal:8090`.

```sh
docker compose -f docker-compose.yml -f observability/docker-compose.yml \
  --profile monitoring up -d --wait prometheus grafana
```

Use the same file options when stopping these services. The host gateway must be
reachable from Docker on port 8090. Use the root file alone for the containerized gateway.
