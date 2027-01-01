# DishDash server

Spring Boot 4 microservices, Java 25, one Maven build. Read `README.md` for the modules and commands, and the decision that covers
an area in `../docs/DECISIONS.md` before changing it. `../dishdash-server-old` is the previous server and the reference for
behaviour: do not change or delete it.

## Before finishing

`./mvnw verify`. After a change that crosses services, also rebuild the images and run `system-test`. After changing
`dishdash-common`, run `./mvnw install -pl dishdash-common` before building a single service.

## Rules

- The apps depend on the exact API: paths, status codes, error codes, messages. The contract is
  `gateway-server/src/main/resources/docs/openapi.json`; change it together with the code, then run `pnpm api:sync` in the apps.
  The gateway serves only the paths in `Routes.java`.
- A service reads and writes only its own database. It asks another with a Feign client from `dishdash-common` (`/internal/**`,
  never public) or hears of a change through an event.
- An event is stored with `OutboxService` in the same transaction as the change. Never send to Kafka directly. Handlers
  (`@OnDomainEvent`) may run twice and must not mind.
- Status changes are conditional updates (`where id and status = expected`), so of two people acting at once one gets a 409.
- Money is `BigDecimal` in code and a decimal string in JSON. Never `double`. The server computes every total itself.
- Someone else's id and an unknown id give the same 404.
- Errors are `AppException` with a stable code. No secrets in messages or logs.
- Time comes from the injected `Clock`.
- Controllers call services; services do not know controllers (`ArchitectureTest`).
- Prefer a Spring starter or Lombok to code of our own. Versions are set only in the root `pom.xml`.
- Flyway migrations only add; old and new versions run side by side during a deploy.
- A simulated provider is never described as a working integration. With `APP_ENV=production` a service refuses to start with
  one unless `ALLOW_DEV_ADAPTERS=true`.

## Do not

- Create GitHub remotes or push without the owner's explicit approval.
- Read `.env`.
