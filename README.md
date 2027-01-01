# DishDash server

The backend of the DishDash customer, delivery-partner, restaurant and admin apps: Spring Boot microservices for AWS. It
replaces the NestJS server in `../dishdash-server-old` and answers exactly the same API (`openapi.json`), so the apps do not
change. Why things are the way they are: `../docs/DECISIONS.md` (D-57 onwards) and `../docs/ARCHITECTURE.md`.

## Run it

Needs Docker (8 GB for it) and Java 25.

```bash
./mvnw package -Pimages -DskipTests     # build the images
docker compose up -d --wait             # start everything: http://localhost:3000, API docs at /docs
docker compose logs -f notification-service   # sign-in codes appear here: [DEV SMS]
cd system-test && npm ci && npm test    # play two whole orders through it
```

Administrator: `admin@dishdash.local` / `dishdash-local-admin`. Every outside provider is simulated; `.env.example` says how to
try a real one. Two demo restaurants: `DEMO_SEED=true docker compose up -d`.

To work on one service, stop its container and start it outside Docker with the profile `ide`, from the IDE or with:

```bash
docker compose stop order-service
./mvnw install -DskipTests -pl dishdash-common
./mvnw spring-boot:run -pl order-service -Dspring-boot.run.profiles=ide
```

With metrics, logs and traces (Grafana at http://localhost:3001):

```bash
TRACING_ENABLED=true docker compose -f compose.yaml -f compose.observability.yaml up -d --wait
```

## The parts

| Module | Does | Local port |
|---|---|---|
| `gateway-server` | The only public door: routes, rate limits, circuit breakers, CORS, security headers, API docs | 3000 |
| `identity-service` | SMS-code and admin sign-in, sessions, 2FA, staff and roles, customers. The only one that signs tokens | 8081 |
| `restaurant-service` | Restaurants, menus, discovery | 8082 |
| `order-service` | Prices, orders and their states, claiming by a partner, live operations | 8083 |
| `payment-service` | PayU or simulated payments, refunds | 8084 |
| `payout-service` | Earnings, bank accounts, daily payouts | 8085 |
| `delivery-service` | Delivery partners, their documents and position, order tracking | 8086 |
| `notification-service` | Push, SMS and email | 8087 |
| `media-service` | Uploads (S3) | 8088 |
| `audit-service` | Who changed what | 8089 |
| `realtime-service` | Live updates (Socket.IO) | 8090, sockets 9089 |
| `config-server`, `eureka-server` | Shared settings; finding each other (Eureka only on your machine: on AWS Kubernetes does it) | 8071, 8070 |
| `dishdash-common` | Library: security, events, errors, money, test support | |
| `system-test` | Whole orders against the running system | |
| `infra` | Helm chart, Terraform, monitoring | |

## Tests

```bash
./mvnw test                              # unit and architecture tests, no Docker
./mvnw verify                            # and integration tests: real PostgreSQL, Redis and Kafka in containers
./mvnw verify -pl payment-service -am    # one service
```

Coverage: `<module>/target/site/jacoco/index.html`.

## CI/CD and AWS

`.github/workflows/ci.yml` tests every pull request. What reaches `main` is built, pushed to ECR, put on staging, and waits for
approval before production. Nothing is published until the repository variable `AWS_ACCOUNT_ID` exists. Setting up AWS, going
back to an older version, and costs: `../docs/DEPLOY_AWS.md`.

## What is not proven

- Nothing has run on AWS yet. Terraform and the Helm chart are validated, not applied.
- PayU, PayU Payouts, MSG91, Expo push, SMTP and S3 are tested against simulated answers only. The old server completed
  payments in PayU's sandbox; this one has not tried.
