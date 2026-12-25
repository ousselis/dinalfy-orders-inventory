# Dinalfy Orders & Inventory

A Java 21 and Spring Boot API for reserving one product variant per order. Demo data represents two cat mat sizes.

## Run the demo

With Java 21, Maven and Docker Compose:

```sh
docker compose up -d
mvn spring-boot:run
```

The application listens on `127.0.0.1:8080`. If PostgreSQL is still starting, wait until it accepts connections before starting the application. Database settings can be set through `DATABASE_URL`, `DATABASE_USER` and `DATABASE_PASSWORD`.

```sh
curl -s http://localhost:8080/api/inventory/CAT-PAD-M
curl -i -X POST http://localhost:8080/api/orders \
  -H 'Content-Type: application/json' \
  -d '{"sku":"CAT-PAD-M","quantity":1}'
```

The response is `201 Created` with a `Location` header. Read that path with GET to see the order, or send POST to the same path followed by `/cancel` to release the stock. Repeating the reservation with no available stock returns `409 Conflict`. Invalid inputs return `400` and unknown records return `404`.

## How a reservation works

The request passes through `InventoryController` to `OrderService`. A conditional SQL update reserves stock only if the requested amount is still available. The stock update and order insert commit in the same transaction. Cancellation updates only a reserved order and restores stock only when the update changed a row. The database enforces positive order quantities and nonnegative inventory.

The first version supports one SKU per order, and reservation requests each create a separate order on success. A client requiring safe reservation retries needs an idempotency key. The local demonstration API has no authentication or Shopify connection.

## Tests

Run `mvn test` for integration tests with H2. To exercise the same tests with PostgreSQL, set `TEST_DATABASE_URL`, `TEST_DATABASE_USER` and `TEST_DATABASE_PASSWORD` to an isolated test database. The test suite resets order data before each test.

## Reference

The domain was informed by [Shopizer](https://github.com/shopizer-ecommerce/shopizer), particularly its split between order handling and product availability. This repository contains an independent implementation.

## Copyright

© 2026 Oussama EL ISMAILI. This notice applies to the original source code and documentation in this repository.
