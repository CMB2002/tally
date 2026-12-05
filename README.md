# Tally

A **double-entry ledger and payments API** built with Java 21 and Spring Boot 3.5.

Ledgers are a good test of backend engineering because they get every hard part at once: money arithmetic, concurrent updates to the same rows, retries that must never double-charge, strict authorisation, and an audit trail that can never be wrong. Tally addresses each of those with a specific technique and **proves it with a test**.

```
$ scripts/smoke-test.sh
ok    alice -> bob 42.50 (201)
ok    retry with same key is replayed (200)
ok    overdraft rejected (422)
      problem type: https://tally.dev/problems/insufficient-funds
ok    bob cannot spend alice's money (403)
      alice balance: 57.50
smoke test passed: 11 checks
```

## What it demonstrates

| Concern | How Tally handles it | Proven by |
|---|---|---|
| **Money correctness** | A `Money` value type over `BigDecimal`, normalised to each currency's minor unit (USD 2, JPY 0). Over-precise input is *rejected*, never silently rounded. Amounts travel as JSON strings. | `MoneyTest` |
| **Double-entry accounting** | Every posting writes exactly one DEBIT and one CREDIT leg with a running `balance_after`. Treasury accounts are the counterparty for money entering or leaving, so the ledger always sums to zero. | `LedgerConcurrencyTest` |
| **Concurrency** | `SELECT … FOR UPDATE` on both accounts, taken in **ascending id order**, so A→B and B→A transfers cannot deadlock. There is also `@Version` optimistic locking, plus a DB `CHECK` against overdraft as the last line of defence. | 300 simultaneous random transfers on virtual threads. Money is conserved, no balance goes negative, and every balance equals the replay of its entries. |
| **Idempotency** | An `Idempotency-Key` header, unique per caller in the DB, plus a SHA-256 fingerprint of the request. Retries return the original result (`200` + `Idempotent-Replayed`), and reusing a key with a different payload gives `422`. Racing duplicates are resolved through the unique constraint. | 20 threads with the same key produce exactly one transfer |
| **Reliable events** | **Transactional outbox**: events commit atomically with the state change. A relay claims batches with `SKIP LOCKED` (safe with many instances) and retries failed sends with an attempt cap. Delivery is at-least-once. | `OutboxRelayTest`, `OutboxSchedulerTest` |
| **Security** | A stateless OAuth2 resource server (HS256 JWT, issuer validated, `roles` claim mapped to `ROLE_*`). Per-resource rules use `@PreAuthorize("@accountAccess.owns(authentication, #id)")`. Users get 403 rather than 404 for other people's ids, so ids can't be probed. Passwords are bcrypt-hashed. | `AccountApiTest`, `TransferApiTest`, `AuthAndOpsApiTest` (including tampered tokens) |
| **Errors** | RFC 9457 `application/problem+json` with stable `type` URIs, field-level validation errors and a `requestId`. Domain failures form a **sealed** exception hierarchy mapped by an **exhaustive pattern-matching `switch`**: add a new failure and the build breaks until it has an HTTP mapping. | API tests |
| **Observability** | Micrometer timers tagged by kind, currency and outcome. An outbox backlog gauge, Prometheus endpoint, Kubernetes liveness/readiness probes, ECS JSON logs in prod, and `X-Request-Id` correlation through MDC (sanitised against log injection). | `AuthAndOpsApiTest` |
| **Architecture** | Layered packages enforced by **ArchUnit**: the domain is Spring-free, controllers never touch repositories, and the outbox is only reachable through its port. | `ArchitectureTest` |
| **Schema** | Flyway migrations with constraints in the database (overdraft, distinct accounts, positive amounts, one leg per direction). Hibernate runs `ddl-auto: validate` only. | Every integration test boots through the migrations |

### Modern Java on display
Records for DTOs, commands, events and configuration · sealed classes and interfaces · pattern-matching `switch` · text blocks · `var` · virtual threads (`spring.threads.virtual.enabled` and `Executors.newVirtualThreadPerTaskExecutor()` in tests) · `HexFormat` · `List.getFirst()` · compiled with `-Xlint:all -Werror`.

## Architecture

```
web ──────────────▶ application ──────────────▶ domain
 Controllers, DTOs    AccountService               Account, Transfer, LedgerEntry
 ProblemDetail map    TransferService              Money, DomainEvent (sealed)
 @PreAuthorize        TransferCommand              LedgerException (sealed)
        │                    │  DomainEventSink (port)
        ▼                    ▼                    ▲
 infrastructure/security  infrastructure/persistence  infrastructure/outbox
  JWT encode/decode        Spring Data repositories     OutboxEventRecorder ─┘ implements port
  AccountAccess (SpEL)     pessimistic lock queries     OutboxRelay + Scheduler → EventPublisher
```

### Transfer flow
```
POST /api/v1/transfers  (Idempotency-Key: k)
  └─ seen (caller, k)? ── yes ─▶ same fingerprint? ─ yes ─▶ 200 Idempotent-Replayed
                     │                            └ no ──▶ 422 idempotency-key-reused
                     no
  └─ BEGIN
       lock min(src,dst) FOR UPDATE; lock max(src,dst) FOR UPDATE
       debit src (status, currency, overdraft rules) · credit dst
       INSERT transfer · INSERT DEBIT leg · INSERT CREDIT leg · INSERT outbox event
     COMMIT ──▶ 201 Created
       └ unique violation on (caller, k)? → a concurrent twin won → re-read → replay
```

## Running it

Requires JDK 21. Maven comes through the wrapper. Behind a corporate proxy, set `MVNW_REPOURL` to your Maven mirror and the wrapper will fetch Maven from there.

```bash
./mvnw spring-boot:run            # dev profile: in-memory H2, demo users, token endpoint
scripts/smoke-test.sh             # in a second terminal
```

- Swagger UI: http://localhost:8080/swagger-ui.html
- Demo users (dev profile only): `alice` / `alice-demo-pass`, `bob` / `bob-demo-pass`, `admin` / `admin-demo-pass`

```bash
curl -s -X POST localhost:8080/api/v1/auth/token \
  -H 'Content-Type: application/json' -d '{"username":"alice","password":"alice-demo-pass"}'
```

### Production-like (PostgreSQL)

```bash
export TALLY_JWT_SECRET="$(openssl rand -base64 48)"
docker compose up --build
```

The `prod` profile reads every secret from the environment, emits ECS JSON logs, and disables the demo token endpoint so tokens come from your IdP. The image is a multi-stage, layered build that runs as a non-root user with a container-aware heap and a liveness `HEALTHCHECK`.

## API

| Method | Path | Who |
|---|---|---|
| `POST` | `/api/v1/auth/token` | anyone (dev only) |
| `POST` | `/api/v1/accounts` | authenticated, opens an account for the caller |
| `GET` | `/api/v1/accounts` | own accounts (admins: all), paginated |
| `GET` | `/api/v1/accounts/{id}` | owner, admin |
| `GET` | `/api/v1/accounts/{id}/entries` | owner, admin. Statement, newest first |
| `POST` | `/api/v1/accounts/{id}/deposits` | admin. Idempotent |
| `POST` | `/api/v1/accounts/{id}/withdrawals` | owner, admin. Idempotent |
| `POST` | `/api/v1/accounts/{id}/freeze` · `/unfreeze` | admin |
| `POST` | `/api/v1/transfers` | owner of the source account. Idempotent |
| `GET` | `/api/v1/transfers/{id}` · `/{id}/entries` | either participant, admin |
| `GET` | `/actuator/health/**` | public |
| `GET` | `/actuator/prometheus`, `/actuator/metrics` | admin |

## Quality gates

`./mvnw verify` runs **47 tests** (unit, integration, concurrency and architecture) and enforces a JaCoCo coverage floor of 80%; current line coverage is about 94%. CI runs the full suite twice, against **H2 and a real PostgreSQL 17** service container, and then builds the Docker image.

| Check | Where | Status |
|---|---|---|
| Full test suite and coverage gate on H2 (PostgreSQL mode) | locally | ✅ 47/47, ~94% line coverage |
| Executable jar boots, smoke test, outbox relay publishing | locally | ✅ |
| Test suite against real PostgreSQL | CI matrix job | ⏳ runs on first push (no Docker available locally) |
| Docker image build | CI | ⏳ runs on first push |

## Project layout

```
src/main/java/com/tally/
  domain/           entities, Money, sealed events and errors (no Spring)
  application/      use cases, commands, outbox port
  infrastructure/   persistence · security · outbox · observability
  web/              controllers, DTOs, ProblemDetail mapping
  config/           validated @ConfigurationProperties, OpenAPI, Clock
src/main/resources/db/migration/   Flyway schema and treasury seed
src/test/java/com/tally/           unit, API, concurrency, outbox and ArchUnit tests
scripts/smoke-test.sh              end-to-end check against a running instance
```

## Roadmap

- Kafka `EventPublisher` with consumer-side deduplication by event id
- Multi-currency FX transfers with locked quotes
- Account closure with balance sweep
- Rate limiting per client (bucket4j) and API keys for service-to-service calls
- Testcontainers-based PostgreSQL tests for local runs

## License

MIT. See [LICENSE](LICENSE).
