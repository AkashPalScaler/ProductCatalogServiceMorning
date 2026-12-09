# ShopNest Catalog Service — Class Notes

A walkthrough of how a request moves through the service, how we added `PATCH /products/{id}` test-first, how we review changes with subagents, and how the catalog fits into an MCP + Notion workflow.

> **Repository:** `ProductCatalogService`
> **Stack:** Java, Spring Boot, Spring Data JPA, MySQL, Flyway, Resilience4j

---

## Contents

1. [What the service does](#1-what-the-service-does)
2. [Endpoints at a glance](#2-endpoints-at-a-glance)
3. [Request lifecycle: `POST /products`](#3-request-lifecycle-post-products)
4. [PATCH `products/{id}`: a test-first change](#4-patch-productsid-a-test-first-change)
5. [Reviewing with subagents](#5-reviewing-with-subagents)
6. [Model Context Protocol (MCP)](#6-model-context-protocol-mcp)
7. [Documenting the service in Notion](#7-documenting-the-service-in-notion)
8. [Resilience exercises](#8-resilience-exercises)
9. [Settings and environment variables](#9-settings-and-environment-variables)
10. [Running and testing](#10-running-and-testing)
11. [Files referenced](#11-files-referenced)

---

## 1. What the service does

The catalog service is the source of truth for ShopNest products. It can:

- list and search **active** products by price and page;
- fetch one product, or generate a marketing "pitch" for it;
- create, replace, partially update, and soft-delete products;
- import products from an external supplier service;
- expose health and circuit-breaker information through Actuator.

It talks to MySQL for storage, an auth service for token validation, and a Groq-compatible service for AI-generated pitches.

---

## 2. Endpoints at a glance

All paths are relative to the application root (default `http://localhost:8080`).

| Method | Path | Purpose | Auth |
|---|---|---|---|
| `GET` | `/health` | Simple health check | Public |
| `GET` | `/products` | Paged search by `minPrice`, `maxPrice`, `page`, `size`, `sort` | Public |
| `GET` | `/products/{id}` | Fetch one active product | Public |
| `GET` | `/products/{id}/pitch` | Generate a short marketing pitch | Public |
| `POST` | `/products` | Create a product | Bearer token |
| `PUT` | `/products/{id}` | Replace a product | Bearer token |
| `PATCH` | `/products/{id}` | Partially update a product | Bearer token |
| `DELETE` | `/products/{id}` | Soft-delete a product | Bearer token + `ADMIN` role |
| `POST` | `/products/import` | Import supplier products | Exempt in the filter |
| `GET` | `/actuator/health` | Actuator health | Public |
| `GET` | `/actuator/circuitbreakers` | Circuit-breaker state | Public |

**Notes**

- `GET` requests bypass `TokenCheckFilter` today. Treat that as a discussion point, not a guarantee for production.
- Soft delete means the row stays in MySQL and `state` becomes `INACTIVE`.
- Product IDs are UUIDs. Category names are reused through `findOrCreateCategory`.

---

## 3. Request lifecycle: `POST /products`

Trace a create request from the first filter to the MySQL table.

1. **`TokenCheckFilter`** (`config/TokenCheckFilter.java`) runs first because it extends `OncePerRequestFilter`. For a `POST` it requires an `Authorization: Bearer …` header and calls `AuthClient.getAuthUserDto`.
2. **`AuthClient`** (`clients/AuthClient.java`) calls the auth service at `GET /auth/validate`. It retries `HttpServerErrorException` up to 5 times with exponential backoff. Missing or invalid tokens return `401`; a non-admin `DELETE` returns `403`.
3. **`ProductController.createProduct`** (`controllers/ProductController.java`) receives the JSON body as a `ProductDto`, maps it with `ProductMapper.toEntity`, and calls `productService.createProduct`.
4. **`StorageProductService.createProduct`** (`services/StorageProductService.java`) is the `@Primary` implementation injected through `IProductService`. It clears any client-supplied id, resolves the category with `findOrCreateCategory`, sets `createdAt`, `lastUpdatedAt`, and `state = ACTIVE`.
5. **`ProductRepository`** (`repositories/ProductRepository.java`) is a Spring Data JPA interface. `save` inserts through Hibernate; the `Product` entity maps to the `product` table and owns a `@ManyToOne` relationship to `Category`.
6. **MySQL** stores the row. On the way back, `ProductMapper.toDto` converts the saved entity to a `ProductDto` and the controller returns `201 Created`.

**Key idea:** controllers speak DTOs, services and repositories speak entities. The mapper is the boundary.

---

## 4. PATCH `/products/{id}`: a test-first change

### Requirement

Only fields present in the request may change. The `id` and `createdAt` must never change. If a category is sent, resolve it with the existing category helper. Return `404` when the product is missing or `INACTIVE`.

### Why a mapper test needs no database

`ProductMapper.applyPatch` is plain Java: it copies non-null fields from a `ProductDto` onto an existing `Product`. No Spring context, no MySQL, no mocking. That makes it the cheapest place to prove the partial-update rules.

### Files that change

| File | Change |
|---|---|
| `mappers/ProductMapper.java` | Add `applyPatch(Product existing, ProductDto patch)` |
| `mappers/ProductMapperTest.java` | Add tests for name-only, several fields, empty patch, category |
| `services/IProductService.java` | Declare `updateProduct(ProductDto patch, UUID id)` |
| `services/StorageProductService.java` | Load the active product, apply the patch, resolve category, save |
| `controllers/ProductController.java` | Add `@PatchMapping("/products/{id}")` and return `404` when the service returns `null` |

### Work order

1. Add `applyPatch` as an **empty method that returns `existing`**, so the new tests compile.
2. Write four tests and run them. They should fail for the right reason, not because the code does not compile.
3. Implement `applyPatch`, then rerun until green.
4. Implement `updateProduct` and the controller endpoint.
5. Run the focused test command and inspect the diff.

```bash
mvn -q test -Dtest=ProductMapperTest
mvn -q test -Dtest='ProductMapperTest,ArrayUtilTest'
git diff --stat
```

> **Important:** do not run plain `mvn test`. The context test needs a live MySQL instance.

### The four behaviours to test

1. Only `name` set → name changes, everything else stays.
2. Description and price set → both change, name and image stay.
3. Empty patch → nothing changes.
4. Category set → category is replaced, other fields stay.

### Implementation shape

```java
public Product applyPatch(Product existing, ProductDto patch) {
    if (patch.getName() != null) existing.setName(patch.getName());
    if (patch.getDescription() != null) existing.setDescription(patch.getDescription());
    if (patch.getPrice() != null) existing.setPrice(patch.getPrice());
    if (patch.getImageUrl() != null) existing.setImageUrl(patch.getImageUrl());
    if (patch.getCategory() != null) {
        // build a Category from the DTO; the service resolves it by name
    }
    return existing;
}
```

`StorageProductService.updateProduct` then:

- loads with `findByIdAndState(id, State.ACTIVE)`;
- returns `null` for missing or inactive products;
- calls `productMapper.applyPatch(...)`;
- calls `findOrCreateCategory(...)` when a category was sent;
- saves and returns the entity.

### Follow-up review question

`updateProduct` currently does not refresh `lastUpdatedAt`. Is that intentional, or should a partial update stamp it? This is a good code-review prompt.

---

## 5. Reviewing with subagents

Use two reviewers in parallel when a change touches behaviour and security.

```
Call 1 — agent: code-reviewer
"Review the last commit (git show HEAD) that adds PATCH /products/{id}.
Load the review-checklist skill first."

Call 2 — agent: security-reviewer
"Review security of this service: TokenCheckFilter and every endpoint in
ProductController, including the new PATCH."

Run both in the background so they start immediately, then show both final
reports unchanged.
```

Keep the reports verbatim. Do not silently "fix" a reviewer's finding before the class has discussed it; the disagreement is often the lesson.

**Review checklist for this change**

- Are `id` and `createdAt` really immutable?
- Does an empty JSON object produce a no-op instead of a `500`?
- Does an `INACTIVE` product return `404`?
- Is category resolution inside the transaction?
- Is the controller still DTO-only?
- Does the new endpoint bypass auth accidentally?

---

## 6. Model Context Protocol (MCP)

### Why MCP exists

Three recurring engineering problems MCP helps with:

1. Finding the **right, current documentation** instead of stale docs.
2. Exposing **internal services and applications** to an assistant.
3. Letting product and support teams **read current data** from managed systems such as this catalog.

### Architecture

```text
Agent (OpenCode)
   │  stdio / JSON-RPC
   ▼
catalog-mcp (Java program)
   │  HTTP
   ▼
Catalog service (:8080)
   │
   ▼
MySQL
```

The MCP process is an adapter. It does not own the data and it does not talk to MySQL directly. Its tools are read-only:

| Tool | Purpose |
|---|---|
| `list_categories` | List categories with product counts |
| `search_products` | Search by price range, sort and page |
| `get_product` | Fetch one product by id |

### Handshake

MCP uses JSON-RPC 2.0. A minimal manual session looks like this:

```json
{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18","capabilities":{},"clientInfo":{"name":"hand-test","version":"0"}}}
{"jsonrpc":"2.0","method":"notifications/initialized"}
{"jsonrpc":"2.0","id":2,"method":"tools/list"}
{"jsonrpc":"2.0","id":3,"method":"tools/call","params":{"name":"get_product","arguments":{"id":7}}}
```

The server advertises tools on `tools/list` and executes one on `tools/call`. Stdout belongs to the protocol, so diagnostics must go to stderr.

### Registering the server

```bash
opencode mcp add --global catalog -- java -jar /path/to/catalog-mcp.jar
```

`CATALOG_URL` can override the catalog base URL. Keep the default local URL out of shared notes if it differs per machine.

### Practice questions

- Which categories do we sell, and how many products are in each?
- Which three products over $100 are the cheapest? Give id, name, and price.
- Summarise the catalog: product count, price range, three biggest categories. Then compare products 7 and 9 in two lines.

### Status in this repository

`CatalogMCPServer.java` is currently commented out. It documents the tool contracts (`list_categories`, `search_products`, `get_product`) and the JSON-RPC server setup, but the runnable MCP server lives in a separate project. The catalog service itself exposes the underlying HTTP endpoints.

---

## 7. Documenting the service in Notion

Use Notion for pages the team will revisit. Keep one-off answers in chat.

### Prompt 1 — create the pages

```text
Read this project. In Notion, create a page called "ShopNest (class demo)".
Inside it, create a page called "Catalog Service" that explains:

- what the service does;
- its endpoints;
- its settings and environment variables;
- how a request travels from the first filter to the database, with class names;
- the steps for a new teammate to run it.

End the page with a line starting "Source:" that lists the files you read.
If you are not sure about something, write "not sure".
These notes will be shared with the team, so never write a password or an API key;
write the setting name only.
```

### Prompt 2 — create a task database

```text
In Notion, inside the page "ShopNest (class demo)", create a database called
"ShopNest Tasks" with columns Task, Status (Not started, In progress, Done),
and Class. Add these rows:

- "Both services live on AWS" (Done, Class 12)
- "PATCH /products/{id} with a test first" (Done, Class 13)
- "Build the catalog MCP server" (In progress, Class 14)
- "Fix the one-sided price filter in the catalog" (Not started, Class 14)
- "Move to Flyway migrations" (Not started, Class 16)
```

### Prompt 3 — update the board

```text
In the Notion database "ShopNest Tasks":
1. Which tasks are not done yet?
2. Mark "Build the catalog MCP server" as Done.
3. Add a row "Docs from chat with Context7" (Done, Class 14).
4. Show me the final list.
```

**Rule:** documentation gets the setting **name**, never the secret value. `DB_PASSWORD` is fine; the password itself is not.

---

## 8. Resilience exercises

The "friend" service on port `9000` is a controllable fault injector. It lets us practise timeouts, retries, and circuit breakers without changing the catalog code.

### Slow friend — thread exhaustion

```bash
curl "localhost:9000/set?delay=20000"

# Fire ten deletes in parallel so they occupy Tomcat threads.
for i in $(seq 1 10); do
  (curl -s -o /dev/null -m 30 -X DELETE localhost:8080/products/$ID \
    -H "Authorization: Bearer $TOKEN" &)
done

sleep 1
curl -s -m 8 -o /dev/null -w "%{http_code}\n" \
  "localhost:8080/products?size=1"
```

Observe how request timeouts and the Tomcat thread limit interact. Both `SERVER_TOMCAT_THREADS_MAX` and the HTTP client timeouts are relevant.

### Flaky friend — failures and retries

```bash
curl "localhost:9000/set?delay=0&fail=70"

ok=0
for i in $(seq 1 20); do
  code=$(curl -s -o /dev/null -w "%{http_code}" -X DELETE \
    "localhost:8080/products/$ID" -H "Authorization: Bearer $TOKEN")
  [ "$code" = "404" ] && ok=$((ok + 1))
done
echo "$ok of 20 got through"
```

With a 70% failure rate, `AuthClient.getAuthUserDto` retries on `5xx` responses. Count how many requests still succeed and compare with the raw failure rate.

### Dead friend — open circuit

```bash
curl "localhost:9000/set?delay=0&fail=100"

for i in 1 2 3 4 5 6 7 8; do
  curl -s "localhost:8080/products/$ID/pitch"
  echo
done

curl -s localhost:8080/actuator/circuitbreakers
```

`GroqClient.chat` is wrapped with `@CircuitBreaker(name = "groq")`. After enough failures the breaker opens, and pitch requests fail fast instead of waiting on a dead dependency.

**Circuit-breaker settings in `application.properties`**

| Setting | Value |
|---|---|
| Sliding window size | 5 |
| Minimum calls | 5 |
| Failure-rate threshold | 50% |
| Wait in open state | 15s |
| Permitted calls in half-open | 3 |

Use a placeholder `$ID` for a real UUID and `$TOKEN` for a valid bearer token. Never paste real tokens into notes or commits.

---

## 9. Settings and environment variables

These files hold configuration:

- `src/main/resources/application.properties` — local profile
- `src/main/resources/application-prod.properties` — production profile

**Names only, no secrets:**

| Setting | Meaning |
|---|---|
| `spring.datasource.url` | JDBC URL for the catalog database |
| `spring.datasource.username` | Database user |
| `spring.datasource.password` | Read from `DB_PASSWORD` |
| `groq.api-key` | Read from `GROQ_API_KEY` |
| `auth.service.url` | Base URL of the auth service |
| `groq.service.url` | Base URL of the Groq-compatible service |
| `SERVER_TOMCAT_THREADS_MAX` | Maximum Tomcat worker threads |
| `spring.http.clients.connect-timeout` | Outbound connect timeout |
| `spring.http.clients.read-timeout` | Outbound read timeout |
| `spring.flyway.baseline-on-migrate` | Flyway baseline behaviour |
| `management.endpoints.web.exposure.include` | Actuator endpoints exposed |

**Never commit** a real password, API key, or bearer token. `.properties` files should reference environment variables, not literal secrets.

---

## 10. Running and testing

### Unit tests (no database)

```bash
mvn -q test -Dtest='ProductMapperTest,ArrayUtilTest'
```

### Single test class while iterating

```bash
mvn -q test -Dtest=ProductMapperTest
```

### Full build

```bash
mvn -q package -DskipTests
```

Use `-DskipTests` while MySQL is unavailable; `package` otherwise runs the same tests as `mvn test`.

### Run locally

```bash
# Requires MySQL and the env vars DB_PASSWORD and GROQ_API_KEY.
mvn spring-boot:run
```

Then check:

```bash
curl localhost:8080/health
curl "localhost:8080/products?size=5"
```

> `mvn test` on its own starts the Spring context and expects MySQL. Use the focused command unless your database is running.

### Migrations

Flyway migrations live in `src/main/resources/db/migration`:

- `V1__baseline.sql` — initial schema
- `V2__ids_to_uuid.sql` — UUID identifiers

`spring.jpa.hibernate.ddl-auto=validate` means the schema must match the entities; Flyway owns the schema changes.

---

## 11. Files referenced

- `controllers/ProductController.java`
- `controllers/HealthcheckController.java`
- `config/TokenCheckFilter.java`
- `services/IProductService.java`
- `services/StorageProductService.java`
- `services/PitchService.java`
- `mappers/ProductMapper.java`
- `repositories/ProductRepository.java`
- `clients/AuthClient.java`
- `clients/GroqClient.java`
- `models/Product.java`
- `models/Category.java`
- `dtos/ProductDto.java`
- `CatalogMCPServer.java` (design notes; currently commented out)
- `src/main/resources/application.properties`
- `src/main/resources/application-prod.properties`
- `src/test/java/com/scaler/productcatalogservice/mappers/ProductMapperTest.java`
