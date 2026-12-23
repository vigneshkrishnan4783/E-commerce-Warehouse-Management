# StockFlow Backend

Multi-warehouse inventory reservation and fulfillment backend service built with Java 21, Spring Boot 3, Spring Data JPA, Bean Validation, Flyway, and PostgreSQL.

## Core Domain Invariants

- `available = onHand - reserved`
- `0 <= reserved <= onHand`
- Quantities are whole non-negative units (`> 0` for stock receipts, reservations, and movements).
- SKU codes are case-sensitive uppercase identifiers (`^[A-Z0-9][A-Z0-9._-]{0,63}$`).
- Seeded warehouses via Flyway migration: `WH-KOC` and `WH-TVM`.

## Tech Stack

- Java 21
- Spring Boot 3.4.3 (Web, Data JPA, Bean Validation)
- Flyway database migrations
- PostgreSQL (primary runtime database)
- H2 in PostgreSQL compatibility mode (`h2` local profile and automated test profile)
- JUnit 5, Spring MockMvc, and multi-threaded concurrency integration tests

## Database Configuration

Default runtime configuration targets PostgreSQL using environment variables with local defaults:

| Environment Variable | Default | Description |
| --- | --- | --- |
| `DB_URL` | `jdbc:postgresql://localhost:5432/stockflow` | PostgreSQL JDBC URL |
| `DB_USERNAME` | `postgres` | Database username |
| `DB_PASSWORD` | `postgres` | Database password |
| `SERVER_PORT` | `8080` | HTTP server port |

No secrets are committed to Git. Override database credentials via environment variables in non-local environments.

### Creating the Local PostgreSQL Database

```bash
createdb stockflow
```

## Running the Application

### With PostgreSQL (Default)

```bash
mvn spring-boot:run
```

### With In-Memory H2 (Local Development Without PostgreSQL)

```bash
mvn spring-boot:run -Dspring-boot.run.profiles=h2
```

## Running Tests

```bash
mvn test
```

To run the full test suite against a local PostgreSQL instance:

```bash
mvn test -Dspring.profiles.active=default \
  -Dspring.datasource.url=jdbc:postgresql://localhost:5432/stockflow_test \
  -Dspring.datasource.username=postgres \
  -Dspring.datasource.password=postgres
```

## Common Error Format

All error responses conform to a single JSON structure without leaking internal server details:

```json
{
  "code": "INSUFFICIENT_STOCK",
  "message": "Requested quantity exceeds available units"
}
```

Status mapping:

- `400 Bad Request` — Malformed JSON, validation failures, invalid query ranges, or duplicate items in a reservation request
- `404 Not Found` — Unknown warehouse, product, or reservation
- `409 Conflict` — Duplicate SKU, inactive product, insufficient stock, idempotency payload mismatch, or conflicting terminal reservation state transition
- `500 Internal Server Error` — Unexpected server error

## API Overview

API endpoints are delivered incrementally through four feature pull requests:

1. **Problem 1 (`feature/p1-catalog`)**: Product catalog, stock receiving, and warehouse inventory queries
2. **Problem 2 (`feature/p2-movements`)**: Cursor-paginated movement history with filtering and aligned database indexes
3. **Problem 3 (`feature/p3-reservations`)**: Atomic multi-SKU concurrent reservations with idempotency
4. **Problem 4 (`feature/p4-fulfillment`)**: Reservation fulfillment, cancellation, and `Asia/Kolkata` daily activity reporting

## Pull Requests

Links to the four reviewed and merged pull requests will be recorded here as each problem is completed.
