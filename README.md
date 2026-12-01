# Commerce & Wallet API

A REST API for a small online store with a built-in wallet. Customers register, browse products, place multi-item orders and pay for them from a wallet. Payments are idempotent, so a retry or a double-click never charges twice.

Built with **Java 21, Spring Boot 3, Spring Security (JWT), Spring Data JPA and MySQL**.


## What it does

- **Users and auth**: register and log in with JWT. Passwords are hashed with BCrypt. Two roles: `CUSTOMER` and `ADMIN`.
- **Products**: public browsing with search, pagination and sorting. Create, update and delete are admin-only.
- **Orders**: place an order with several items. The server calculates the total from current prices and reduces stock atomically. Orders move through `PENDING`, `PAID`, `SHIPPED` and `CANCELLED`, and invalid moves are rejected.
- **Wallet and payments**: every user has a wallet. Funding goes through a mocked payment gateway (no real money). Paying an order debits the wallet and writes to an append-only transaction ledger. Cancelling a paid order refunds it.
- **Idempotency**: money endpoints require an `Idempotency-Key` header. Repeating a request with the same key returns the original result without moving money again.
- **Error handling**: validation errors, a global exception handler and consistent JSON error responses with the right status codes.

## Tech stack

| Area | Choice |
|---|---|
| Language / framework | Java 21, Spring Boot 3 |
| Security | Spring Security, JWT (jjwt), BCrypt |
| Persistence | Spring Data JPA (Hibernate), MySQL 8 |
| Docs | OpenAPI / Swagger UI (springdoc) |
| Tests | JUnit 5, Mockito, AssertJ, MockMvc, H2 (integration tests), JaCoCo |
| DevOps | Docker (multi-stage), Docker Compose, GitHub Actions |

## Project structure

```
src/main/java/.../
├── config/        Security, OpenAPI and admin seeding configuration
├── controller/    REST endpoints (Auth, User, Product, Order, Wallet)
├── dto/           Request and response objects (entities are never exposed)
├── entity/        JPA entities (User, Product, Order, OrderItem, Wallet, WalletTransaction)
├── enums/         Role, OrderStatus, TransactionType
├── exception/     Custom exceptions and the global exception handler
├── gateway/       PaymentGateway interface and the mock implementation
├── repository/    Spring Data repositories
├── security/      JWT service, authentication filter, user details service
└── service/       Business logic
```

## Database design

```
tbluser ──1:1── tblwallet ──1:N── tblwallet_transaction
   │
   └──1:N── tblorder ──1:N── tblorder_item ──N:1── tblproduct
```

| Table | Purpose |
|---|---|
| `tbluser` | Accounts: name, unique email, BCrypt hash, role |
| `tblproduct` | Catalogue: name, description, price, stock |
| `tblorder` | Order header: owner, status, server-calculated total |
| `tblorder_item` | Order lines: product, quantity, price snapshot at order time |
| `tblwallet` | One per user: balance and a version column for optimistic locking |
| `tblwallet_transaction` | Append-only ledger: type (`FUND`, `DEBIT`, `REFUND`), amount, balance after, unique idempotency key |

Money is stored as `DECIMAL` and handled as `BigDecimal`, never floating point.

## Getting started

### Prerequisites

- Java 21 and Maven (or use the included Maven wrapper)
- MySQL 8, **or** Docker

### Environment variables

No secrets are hardcoded. The app reads everything sensitive from the environment. See `.env.example`.

| Variable | Purpose |
|---|---|
| `DB_URL` | JDBC URL (default `jdbc:mysql://localhost:3307/commerce_db`) |
| `DB_USERNAME` | Database user (default `root`) |
| `DB_PASSWORD` | Database password |
| `JWT_SECRET` | Base64 signing key, at least 32 bytes |
| `ADMIN_EMAIL` / `ADMIN_PASSWORD` | Optional: creates the first admin account at startup |

Generate a JWT secret:

```bash
openssl rand -base64 32
```

On Windows PowerShell:

```powershell
$b = New-Object byte[] 32; [Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b); [Convert]::ToBase64String($b)
```

### Option A: Docker Compose (app and MySQL)

```bash
cp .env.example .env      # then edit the values
docker compose up -d --build
```

The API is at `http://localhost:8080`. Avoid `$` characters in passwords inside `.env`, because Compose treats them as variables.

### Option B: Local MySQL

1. Create the database and a dedicated user:

   ```sql
   CREATE DATABASE commerce_db;
   CREATE USER 'commerce'@'localhost' IDENTIFIED BY 'choose_a_strong_password';
   GRANT ALL PRIVILEGES ON commerce_db.* TO 'commerce'@'localhost';
   ```

2. Set the environment variables (example for bash):

   ```bash
   export DB_URL=jdbc:mysql://localhost:3306/commerce_db
   export DB_USERNAME=
   export DB_PASSWORD=choose_a_strong_password
   export JWT_SECRET=<your base64 secret>
   export ADMIN_EMAIL=admin@example.com
   export ADMIN_PASSWORD=12345678
   ```

3. Run:

   ```bash
   mvn spring-boot:run
   ```

Tables are created automatically on first start (`ddl-auto: update`). For production you would replace this with Flyway or Liquibase migrations.

### API docs

- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Health check: `http://localhost:8080/actuator/health`

In Swagger, log in via `POST /api/auth/login`, click **Authorize**, and paste the token (without the word `Bearer`).

## API endpoints

| Method | Path | Access | Description |
|---|---|---|---|
| POST | `/api/auth/register` | Public | Register a customer account |
| POST | `/api/auth/login` | Public | Log in, returns a JWT |
| GET | `/api/users/me` | Authenticated | Current user's profile |
| GET | `/api/products` | Public | List products (`q`, `page`, `size`, `sortBy`, `direction`) |
| GET | `/api/products/{id}` | Public | Get one product |
| POST | `/api/products` | Admin | Create a product |
| PUT | `/api/products/{id}` | Admin | Update a product |
| DELETE | `/api/products/{id}` | Admin | Delete a product |
| POST | `/api/orders` | Customer | Place an order |
| GET | `/api/orders` | Authenticated | List my orders |
| GET | `/api/orders/all` | Admin | List all orders |
| GET | `/api/orders/{id}` | Owner or admin | Get one order |
| POST | `/api/orders/{id}/pay` | Customer | Pay from wallet (needs `Idempotency-Key`) |
| POST | `/api/orders/{id}/cancel` | Owner or admin | Cancel; restores stock, refunds if paid |
| POST | `/api/orders/{id}/ship` | Admin | Mark a paid order as shipped |
| GET | `/api/wallet` | Customer | Wallet balance |
| POST | `/api/wallet/fund` | Customer | Fund wallet via mock gateway (needs `Idempotency-Key`) |
| GET | `/api/wallet/transactions` | Customer | Ledger history (paginated) |

### Order status flow

```
PENDING ──pay──> PAID ──ship──> SHIPPED
   │               │
   └─cancel─> CANCELLED <─cancel (refund)
```

## Example requests

Register and log in:

```bash
curl -X POST http://localhost:8080/api/auth/register \
  -H "Content-Type: application/json" \
  -d '{"fullName":"Ada Obi","email":"ada@example.com","password":"Passw0rd!23"}'

curl -X POST http://localhost:8080/api/auth/login \
  -H "Content-Type: application/json" \
  -d '{"email":"ada@example.com","password":"Passw0rd!23"}'
```

Search products (public):

```bash
curl "http://localhost:8080/api/products?q=phone&size=5&sortBy=price&direction=asc"
```

Fund the wallet, place an order, and pay for it:

```bash
TOKEN=<token from login>

curl -X POST http://localhost:8080/api/wallet/fund \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: fund-0001" \
  -H "Content-Type: application/json" \
  -d '{"amount": 500000.00}'

curl -X POST http://localhost:8080/api/orders \
  -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" \
  -d '{"items":[{"productId":1,"quantity":2}]}'

curl -X POST http://localhost:8080/api/orders/1/pay \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: pay-order-1-0001"
```

Running the last command again with the same key returns the same transaction and does not charge twice.

Error responses share one shape:

```json
{
  "timestamp": "2026-12-01T10:15:30",
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed",
  "details": { "price": "must be greater than or equal to 0.01" }
}
```

| Status | Meaning in this API |
|---|---|
| 400 | Validation failure, malformed body, missing or invalid `Idempotency-Key` |
| 401 | Missing, invalid or expired token; wrong login |
| 402 | Insufficient wallet balance |
| 403 | Authenticated but not allowed (wrong role) |
| 404 | Not found (also returned for other users' orders, so ids can't be probed) |
| 409 | Conflict: duplicate email, insufficient stock, invalid order transition, lock contention |
| 422 | `Idempotency-Key` reused for a different request |

## Design decisions

- **Server-side totals**: the order request contains only product ids and quantities. Prices come from the database, so a client can't set its own price. Each order line stores a price snapshot, so later price changes don't rewrite history.
- **Transactions**: placing an order, paying and cancelling each run in a single `@Transactional` method. If any step fails (for example, stock runs out on the second item), everything rolls back and stock and money stay consistent.
- **Concurrency**: product rows are locked with `SELECT ... FOR UPDATE` in ascending id order (avoiding deadlocks), so two buyers can't both take the last item. Orders and wallets are locked the same way during payment and cancellation, and the wallet also has a `@Version` column for optimistic locking.
- **Idempotency**: the unique constraint on `idempotency_key` is the database-level guard. The service locks the wallet, checks for an existing key, and returns the stored result for a matching retry or rejects a mismatched one with 422. Server-generated keys use a reserved `sys-` prefix that clients can't send.
- **Append-only ledger**: money movements are new rows (`FUND`, `DEBIT`, `REFUND`) with the balance after each, never edits.
- **Security habits**: no secrets in the repo, DTOs everywhere so password hashes never leave the server, logs contain ids but never emails, tokens, passwords or card data, generic error message for unexpected failures, same message for wrong email and wrong password, and only the `health` actuator endpoint is exposed.

## Testing

```bash
mvn verify
```

- **Unit tests** (JUnit 5 and Mockito) cover the service layer: order totals and stock, rollback paths, idempotent funding and payment, refunds, ownership checks.
- **Integration tests** boot the full application against an in-memory H2 database and call the real endpoints: auth and role rules, the full fund, order, pay, cancel and refund flow, and server-side price calculation.
- **Concurrency tests** fire parallel requests to prove only one of two buyers gets the last item, and that five simultaneous payments with the same key (or with different keys) charge exactly once.
- **JaCoCo** enforces a minimum of 60% line coverage; the build fails below that. The HTML report is at `target/site/jacoco/index.html`.

## CI

GitHub Actions (`.github/workflows/ci.yml`) runs on every push and pull request:

1. **build-and-test**: `mvn verify`, including the coverage gate, and uploads the JaCoCo report.
2. **docker-smoke-test**: builds the Docker image, starts the stack with real MySQL 8.4, waits for the health check, and logs in as the seeded admin.

## Known limitations and next steps

- Schema is managed by Hibernate `ddl-auto: update`; a production setup would use Flyway migrations.
- The payment gateway is a mock called inside the transaction. A real integration would create a pending record, call the provider, and confirm through a webhook.
- Product search uses `LIKE`; a MySQL `FULLTEXT` index would scale better.
- JWT access tokens only, with no refresh tokens or logout/revocation.
- No rate limiting on login.
- Possible extensions: publish order events to Kafka or RabbitMQ, email notifications, order history for admins with filters.

## Author

Michael Shoyoye. Built as a Spring Boot portfolio project.
