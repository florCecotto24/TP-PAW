# Repository guidance

`AGENTS.md` holds the conventions this repository follows: modules, layers, REST, persistence and tests. It is the only context file in the repo.

## Commands

```bash
# Build all modules (includes frontend npm build → WAR)
mvn clean install

# Run the web application (API + packaged SPA)
mvn compile -pl webapp -am
mvn jetty:run -pl webapp

# SPA dev server (proxies /api and /paw-2026a-08/api → Jetty)
cd frontend && npm run dev

# Run all tests
mvn test

# Run a single test class (-am builds the modules it depends on)
mvn test -pl persistence -am -Dtest=CarJpaDaoTest -Dsurefire.failIfNoSpecifiedTests=false

# Frontend Vitest only
cd frontend && npm test
```

The app is served at `http://localhost:8080/` with context path **`/paw-2026a-08`** (same as Pampero; set by the Jetty `contextPath` in `webapp/pom.xml` and by the WAR name on Tomcat):

- **SPA UI**: `http://localhost:8080/paw-2026a-08/...` (client routes)
- **REST API**: `http://localhost:8080/paw-2026a-08/api/...`

On **Pampero** the public URL is **`…/paw-2026a-08/`**. Plain `mvn clean package` embeds Vite `base` `/paw-2026a-08/`.

During SPA development, Vite typically serves the UI on its own port with `base: '/'` (`npm run dev`) and proxies API calls to Jetty.

## Building and running

### Prerequisites

- Java 21
- Maven
- PostgreSQL reachable with the credentials (`spring.datasource.url`, `spring.datasource.username`, `spring.datasource.password`) of `webapp/src/main/resources/application/application-local.properties` (profile `local`, which `jetty:run` sets) or `application-deployed.properties` (any other profile). Both are gitignored and copied from their `.example` files; `application.properties` holds only the shared settings, no secrets.
- **Node 20+** for local SPA work. Full Maven builds install Node via `frontend-maven-plugin`.

**Jetty + SPA:** `jetty:run` serves `target/webapp-composite/` (`WEB-INF` from `webapp/src/main/webapp/` merged with `frontend/dist/` from the last `npm run build`). Run `mvn compile -pl webapp -am` before Jetty so the frontend build is current, and `mvn install -DskipTests` after changing another module, since `jetty:run -pl webapp` takes the other modules from the local Maven repository; do not commit hashed bundles under `webapp/src/main/webapp/public/`.

### Data source and schema (JPA)

PostgreSQL **`DataSource`** is built in **`RydenDataSourceFactory`**: it applies **`classpath:db/ryden_baseline.sql`** only on databases without Flyway history, then runs **Flyway** on **`classpath:db/migration/`** (`V2__`, `V3__`, …).

At runtime, **`application.properties`** must keep `hibernate.hbm2ddl.auto=update` — **course requirement** (do not change to `none` / `validate`). `WebConfig#entityManagerFactory` reads that property. Flyway still applies versioned migrations (`V<number>__<description>.sql`) via **`RydenDataSourceFactory`**; auto-DDL does not replace shipping migrations. The dialect is `PostgreSQL10Dialect`. `unique = true` on a column that already exists creates nothing under `update`, so every one-to-one FK gets its `UNIQUE` from a migration, named `<table>_<column>_unique`. Flyway flags: `baselineOnMigrate(true)`, `baselineVersion("1")`, `failOnMissingLocations(true)`.

## Architecture

This is a **car rental platform**: multi-module **Maven**, strict layer separation. The browser UI is a **React SPA**; the server exposes a **Jersey/JAX-RS** hypermedia REST API. Spring Framework 5.3 provides DI, transactions, JPA, security, and mail — not MVC view rendering.

### Module dependency chain

```
models ← persistence-contracts ← persistence
models ← service-contracts ← services (which also uses persistence-contracts)
webapp compiles against service-contracts only; services and persistence are runtime dependencies
```

`frontend` builds with `frontend-maven-plugin` before `webapp`; `maven-war-plugin` embeds `frontend/dist` into the WAR.

### Module responsibilities

- **models** — JPA entities (`domain/`), transport DTOs by domain (`dto/car/`, `dto/reservation/`, …; REST wire DTOs live in `webapp/.../dto/rest/`), mail payloads (`email/`), `security/UserRole` and `util/` by concern. `util/time/AppTimezone.WALL_ZONE` is the single source of the business timezone; UI page sizes live in `AppPaginationProperties` (webapp), never in services.
- **persistence-contracts** — DAO interfaces (`CarDao`, `ReservationDao`, …).
- **persistence** — JPA DAOs under feature packages (`persistence/car/`, `persistence/reservation/`, …) as `*JpaDao` (`LocationDao` is `CabaNeighborhoodCatalog`, loaded once at startup; its public pages come from the table). Tests run against HSQLDB.
- **service-contracts** — Service interfaces, shared exceptions, `MessageKeys` for i18n codes.
- **services** — Business logic, email, async mail tasks, scheduling.
- **frontend** — Vite + React 18 + TypeScript SPA (`ryden-spa`). Feature-sliced UI under `frontend/src/features/`; hypermedia client under `frontend/src/api/`.
- **webapp** — Jersey JAX-RS resources (`controller/`, filter-mapped at `/api/*`), REST DTOs (`dto/rest/`), JWT security, `SpaFallbackFilter`, `application/application.properties`, static SPA shell merged at build time (`index.html` + `/public/` from `frontend/dist/`). Mail SMTP properties under `classpath:mail/config/`; HTML templates and `MailMessages` live in **`services`** (`classpath:mail/html/`, `classpath:mail/messages/`).

### Key conventions

- **Dependency injection**: Constructor injection with `@Autowired`.
- **Persistence**: JPA via Hibernate. DAOs use `@PersistenceContext EntityManager em` with `em.find`, `em.persist`, JPQL (`em.createQuery("FROM …", …)`), and **`em.createNativeQuery`** for DTO projections (`Object[]`) and read-only reporting. For **writable** work, prefer mutating **managed entities** (dirty checking at flush) over bulk JPQL `UPDATE`/`DELETE` or native `executeUpdate()` on entity-mapped tables unless the PR documents a justified exception. Prefer **named parameters** (`:name`) in native SQL for clarity and safe binding. `*JpaDao` classes are `@Repository` and `@Transactional` where appropriate; `EntityManagerFactory` and `JpaTransactionManager` are wired in `WebConfig` (runtime) and `TestPersistenceConfig` (tests). Entities are scanned from `ar.edu.itba.paw.models`.
- **Pessimistic locks**: take row locks through the DAO's `findForUpdate` helper (`em.find`, then `em.flush()` and `em.refresh(entity, LockModeType.PESSIMISTIC_WRITE)`; see `ReservationJpaDao`, `CarJpaDao`, `UserJpaDao#getUserByIdForUpdate`). Never `em.find(…, PESSIMISTIC_WRITE)` alone: with `OpenEntityManagerInViewFilter` the entity is usually already in the persistence context, and Hibernate then locks the row without re-reading it, so the checks after the lock run on stale values. Decide state-dependent values (refund required, deadlines) inside the locked DAO method, not from the copy the service loaded earlier. Lock order: a user row before car rows (account deletion, reservation creation, insurance and gallery uploads, whose file insert share-locks the owner), before its password reset and email verification codes (issuing, using or discarding them) and its OTP attempt windows, and before the reservation for refund receipts (their insert share-locks the owner) and the rated reviews of a rider (the insert share-locks the car, whose average is then written), and several cars by ascending id, so two transactions cannot deadlock. Approving or rejecting catalog entries locks the brand, then its models by id, then their cars, and never an owner after them: publishing a car, or choosing its model, holds the owner's row while its foreign key waits for the model. That is why a car that an approval puts back on the market is republished after the commit (`CarServiceImpl#markModelValidated`). `OtpPurgeService` deletes expired rows without the user lock, one table per transaction, so it never holds rows of one table while waiting for another. A method that must tolerate the row being gone takes the lock with a query (`setLockMode`) instead: refreshing a deleted row throws and marks the transaction rollback-only (`OtpAttemptWindowJpaDao`, `CarBrandJpaDao`, `CarModelJpaDao`).
- **Optimistic locks**: `User`, `Car` and `Reservation` carry `@Version`. A write based on a stale copy fails with `OptimisticLockingFailureException`, mapped to `409 error.conflict` (`OptimisticLockingFailureExceptionMapper`). Methods that lock with `findForUpdate` refresh the row, so they write the current version. A bulk JPQL or native `UPDATE` on those tables must also do `version = version + 1`.
- **Current time**: services and DAOs read it from the injected `Clock` bean (`OffsetDateTime.now(clock)`, `LocalDate.now(clock.withZone(AppTimezone.WALL_ZONE))`), never from `now()` without it. When the service already passes `now` to a DAO method, the DAO uses that value. DAO tests fix it with `TestClock#fixAt`; service tests pass a `Clock.fixed`.
- **Entity mapping**: Prefer `@ManyToOne` / associations with `FetchType.LAZY` where the domain already models them (e.g. `Reservation` → `Car`, `Car` → `User` owner). Older scalar-FK + explicit JPQL join patterns may still appear in places; do not introduce new ones without cause. `OpenEntityManagerInViewFilter` is on for every request (`web.xml`), so REST code may navigate the LAZY associations of one entity; lists still pre-fetch them in the DAO (see **N+1 queries**).
- **Enum persistence**: taxonomy enums (`Car.Type`, …) may use `@Enumerated(EnumType.STRING)`; lifecycle enums (`Car.Status`, `Reservation.Status`) use **`AttributeConverter`** implementations that persist **lowercase** names to match legacy SQL and `LOWER(status)` filters.
- **IDs**: sequences use `@GeneratedValue(strategy = GenerationType.SEQUENCE, …)` with `@SequenceGenerator(…, allocationSize = 1)` aligned with PostgreSQL sequences.
- **Pagination**: paginate in SQL (`LIMIT`/`OFFSET` + separate `COUNT`) — never overfetch and slice in memory. For entity queries with joins, avoid relying on `setFirstResult` / `setMaxResults` alone on large sets — prefer ID-page + `IN` fetch or DTO-native queries.
- **Configuration**: Java `@Configuration` (`WebConfig`, `SpringMailConfig`, `WebAuthConfig`, …) plus `web.xml` for servlet/filter bootstrap (Jersey `ServletContainer` as a **filter** on `/api/*`). Properties from `application/application.properties`, plus `application-local.properties` (profile `local`) or `application-deployed.properties` (any other profile).
- **Dependency versions**: Root `pom.xml` `<dependencyManagement>`, which imports the Spring, Spring Security, Jackson and Jersey BOMs; child POMs omit versions where managed. JPA stack: Hibernate 5.6.x, `javax.persistence-api` 2.2, `spring-orm` aligned with Spring 5.3. Jersey version: `jersey.version` in root POM.
- **UI**: source in `frontend/src/`; production assets come from `frontend/dist/` (`index.html` + `/public/`) and are merged into the WAR and Jetty composite webapp at build time. Static images live under `frontend/src/assets/images/` and are **imported** from components, so Vite emits them hashed under `/public/` (immutable cache); do not add images under `webapp/src/main/webapp/`. Deep links are handled by `SpaFallbackFilter` (HTML GETs → `/index.html`).
- **Component scan** (`WebConfig`): `ar.edu.itba.paw.webapp.controller`, `.exception.mapper`, `.util`, `.support`, `.security`, `.validation`, `.config.properties`, plus `ar.edu.itba.paw.services`, `.persistence`, `.mail`, `.policy`, `.scheduling`, `.util`. **Excludes** Spring `@Controller` (no MVC controllers). Servlet listeners are declared in `WEB-INF/web.xml`.

## Database

Tests use **in-memory HSQLDB** via `TestPersistenceConfig` (`schema-hsqldb.sql` in `persistence/src/test/resources`) — no PostgreSQL required for tests. `schema-hsqldb.sql` has two identical copies (`persistence` and `webapp` test resources) that mirror PostgreSQL after the last migration: same types (`TIMESTAMP WITH TIME ZONE`), constraints and `ON DELETE` actions; every migration changes both. `HsqlTimestampTzDialect` makes native queries read those timestamps as `java.sql.Timestamp`, as PostgreSQL does. Where useful, tests combine `JdbcTemplate` and the test `EntityManagerFactory` on the same `DataSource` to assert persisted state independently of the DAO under test.

### Flyway migrations

New migrations: `V<number>__<description>.sql` under `webapp/src/main/resources/db/migration/`, with the next free number. Never rename or edit a migration once applied: Flyway checksums must stay stable across deploys.

## Internationalization (i18n)

- **Server messages / errors**: `ReloadableResourceBundleMessageSource` with `classpath:messages/messages` and `classpath:messages/exception/exception-messages`. Used by the Jersey exception mappers and `LocalValidatorFactoryBean`; Jersey's `@Valid` reads the same `messages/messages` bundle through `ValidationContextResolver`. Spanish and English property files.
- **Server locale**: `RydenLocaleResolver` — priority: the request's supported `Accept-Language`, else the signed-in user's `latest_locale` (stored at sign-up, then by `PATCH /users/{id}`), else **Spanish** (`SupportedLocales.DEFAULT`); no cookie takes part, and every error carries `Vary: Accept-Language`. `LocaleMessages` resolves keys via `MessageSource` + `LocaleContextHolder`.
- **SPA UI**: **i18next** + react-i18next in `frontend/src/i18n/` — default **`es`**, fallback **`en`**. Feature modules export `*I18n` `{ es, en }` (e.g. `features/profile/i18n.ts`) merged with shared `locales/*.json`. Logged-in preference can sync via user `latestLocale` (PATCH `/users/{id}`).
- **Mail**: `mail/messages/MailMessages.properties`, `MailMessages_es.properties`, `MailMessages_en.properties` under **services**. `@Async` mail must not rely on `LocaleContextHolder` — capture locale on the request thread (e.g. reservation mail payload getters).
- **Exception keys**: `exception-messages.properties`, aligned with `ar.edu.itba.paw.exception.MessageKeys`.

## Email

- Configured in `SpringMailConfig` (`mail/config/emailconfig.properties`, `mail/config/javamail.properties` under webapp).
- HTML templates use keys such as `mail.reservationConfirmation.*` (templates under `services/.../mail/html/`).
- Async sending uses `mailTaskExecutor` from `WebConfig`.

## Security

Configured in **`WebAuthConfig`**: Spring Security 5.8.16, `@EnableWebSecurity`, `SecurityFilterChain`, `RydenAuthenticationProvider` (it combines the password and the mailed codes, so it loads the account itself instead of through a `UserDetailsService`), **`JwtAuthenticationFilter`**. **Stateless** JWT (`SessionCreationPolicy.STATELESS`); **CSRF disabled**; no remember-me / form-login session auth.

- **Login**: `Authorization: Basic` on a probe request → response headers `X-Access-Token` / `X-Refresh-Token`; `Link` rel `authenticated-user` carries the user URN (no `/me`).
- **API calls**: `Authorization: Bearer <access>`; refresh with the refresh token when access expires (SPA retries once on 401, one shared refresh for concurrent 401s, never ahead of the request). An invalid or expired Bearer is a 401 even on public endpoints; if the refresh is rejected too, the SPA drops the session and repeats the request without `Authorization`.
- **Rate limits**: per account, never per IP nor in memory: windows in `otp_attempt_windows` (`OtpAttemptLimiter`, limits in `application.properties`) count, each on its own, the wrong passwords sent with Basic (`PasswordLoginService`), the codes tried with Basic (only while the account has an active one), the verification codes issued and the password-reset codes issued. Both codes are asked for with `POST /users` and an `{"email": …}` body, the password-reset or verification-code vendor type, no session; a well-formed request always gets a 204, whether the address has an account or not, is verified or not, already has an active code or has spent its quota, so it never tells whether an email is registered (an unverified account gets no reset code and counts nothing). Wrong passwords and codes tried past the limit answer 429 with `Retry-After` in seconds. Past the limit of wrong passwords no password is compared, the right one included (`OtpAttemptLimiter#requireLoginAllowed`), so the limit really slows down a guess; the right password before the limit clears the count. Past that limit the reset code still gets in, so a third party cannot lock an owner out, while its own attempts last, and completing the reset clears that count too. `OtpPurgeScheduler` (`app.scheduler.otp-purge.cron`) deletes the expired codes and the windows older than the longest window, one bulk `DELETE` per table, each in its own transaction. The SPA and the mails read how long a code lasts from `app.validation.otp-code-ttl-minutes` (`user.otpCodeTtlMinutes` of the client config), never from a typed number.
- **Mailed codes**: `Basic email:code` with a password-reset or verification code answers only the `Link` rel `authenticated-user`, no tokens, and authorizes nothing but `PATCH` of that user (`AccountCodeAuthenticationToken`), which uses the code up: the new password for a reset, `{"emailVerified": true}` alone for a verification, which answers `X-Access-Token` / `X-Refresh-Token` as a sign-in would. A GET never verifies an account.
- **Accounts without a password hash** (legacy): a verified one signs in with Basic only through the password reset; anything else is a 401 `password_reset_required`, and the SPA links to `/forgot-password`. No password is ever mailed.
- **Access checks**: when who may call an endpoint is a precondition on its path or query params, it is a `@PreAuthorize` on the resource method backed by a `*ResourceAccess` predicate (for example `CarResourceAccess#canListCars`, `ReservationResourceAccess#canListReservations`). A check on the bound body may also be a `@PreAuthorize` (`createUser`: only an admin creates an admin). Only a decision that depends on the parsed body or the negotiated representation (`car.private`, `availability.private`, per-field `PATCH`) stays in the support, through the same `*ResourceAccess` bean. `AdminService` trusts its caller and does not ask for the role again.
- **SPA storage**: Zustand session store + localStorage (`frontend/src/session/`).
- **Closed by default**: outside `/api` everything is public (the WAR only holds the SPA build there, so data always goes through `/api`); under `/api` only an exact list of public routes in `WebAuthConfig` and the requests no controller serves (`UnservedApiRequestMatcher`: Jersey answers them 404 or 405) pass without a session, and the last rule stays `anyRequest().authenticated()`. A new public endpoint goes in the list of `WebAuthConfig` **and** in the one of `AnonymousRoutesHttpTest`, which calls every route without a session.

**Do not** add or replace auth configuration outside `WebAuthConfig`. Do not reintroduce cookie session login for the API.

## Dates and business rules (high level)

- Car availability and reservation datetimes use wall zone `AppTimezone.WALL_ZONE` (Argentina) when parsing server-side. `AppTimezone` (in `models/util/time/`) is the single source of truth — never hardcode `ZoneId.of("America/Argentina/Buenos_Aires")` again. The REST DTOs write every date-time with `RestDateTimes` (UTC, to the millisecond), so a `201` and the `GET` of its `Location` carry the same text.
- **Publishing / availability**: valid date order; period end not before **today** in that zone (`CarAvailabilityServiceImpl` and related car services); a new period, or one whose dates are edited, is not shorter than the car's `minimumRentalDays`, which only `POST /cars` and `PATCH /cars/{id}` set; a `PATCH` does not raise that minimum above the length of a period that still decides some day from today on.
- **Availability layers**: `car_availability` rows are layered, and each day belongs to the newest row that covers it (`CarAvailability.NEWEST_FIRST`; WITHDRAWN rows mask). Editing or withdrawing a row only changes the days it still decides, never those of a newer row. A row a reservation was priced with (`ReservationAvailabilityService#isReferencedByReservation`) is that reservation's pickup snapshot (`links.availability` of the reservation, which its rider always reads, with the street number once the payment receipt is in): it never changes in place, new terms go in a new row on top, and a `DELETE` covers it with WITHDRAWN rows instead of deleting it. Without a reservation, an edit changes the row in place (same id and `created_at`, so the same layer) and a `DELETE` deletes it, and WITHDRAWN rows go only where an older OFFERED row would show through. A row is *current* while it is OFFERED and still decides some day (`CarQueries.decidesSomeDay`, in SQL): `GET /cars/{id}/availabilities` lists the current rows and nothing else, the same for everyone; the item, `GET /cars/{id}/availabilities/{availabilityId}`, also gives the owner and admins, with either type, the withdrawals and the rows a reservation was priced with (`kind` tells them apart). The days, computed, are `GET /cars/{id}/bookable-segments` (`?offered=true` for the owner's calendar): segments have no `self`, and `links.availability` is the row they come from. The search, the "from" price, the price filter and the market figures apply the same rule: only OFFERED rows that still decide some day from today on count, never "an OFFERED row exists".
- **Reserving**: pickup day not before **today**; interval must fit published availability (`ReservationPricingServiceImpl` / reservation services). A new reservation names one availability, whose row has to span the whole interval, and every day has to be offered; the search by dates (`CarQueries.canBookEveryDay`) finds only the cars that meet both. Moving a reservation (`PATCH` with `startDate` and `endDate`) takes plain days, and each one gets the handover time in force: the owner may have changed it since.
- **Flatpickr**: `minDate: wallTodayYmd()` (today in the business zone) in SPA calendars (e.g. `useSearchDatePickers`, `DetailReservationInlineCalendar`) complements server validation.

## Development conventions

### Coding style

- **DI**: Constructor `@Autowired` as in existing code.
- **Service ↔ persistence**: Each `*ServiceImpl` injects its own DAOs. Cross-aggregate access goes through peer services (`UserService`, `ReservationService`, …). Use `@Lazy` on one constructor param when two services need each other to break cycles.
- **Cross-DAO access**: a DAO does not inject another one. What several DAOs need for a page of cards comes from a helper with one batch query per page, where asking per car would be an N+1: `CarFromPrices` for the "from" price and `CarCoverPictures` for the covers, also those of the reservation cards. Read-only SQL may look at a table of another aggregate when asking its service per row would be an N+1: reservations in the search by dates (`CarSearchJpaDao`) and in the order of the owner's cars (`CarJpaDao`), reviews in the reservations due for an email or step (`ReservationNotificationJpaDao`), users in the blocked owners who owe no overdue refund receipt any more (`ReservationRefundProofJpaDao`). Joins along the DAO's own associations (a review's reservation and car) are not exceptions. `ReservationJpaDao#hasRiderReview` also reads reviews, for one row, inside the locked claim. A new exception is documented here and in the DAO.
- **Scheduling** (`services/.../scheduling` or `ar.edu.itba.paw.scheduling`): `@Scheduled` beans call services only, not DAOs.
- **Validation**: Jersey's `ValidationFeature` checks `@Valid` parameters with `ValidationContextResolver` (messages, field names, and Spring's `SpringConstraintValidatorFactory`, so each constraint gets its own validator instance: a shared `@Component` singleton would let one constraint's `initialize` overwrite another's); `LocalValidatorFactoryBean` in `WebConfig` serves `FormValidationSupport`. A JSON body parameter is always `@NotNull @Valid` (an empty or `null` body is then a 400 on `body`, checked before `@PreAuthorize`), and an optional text field that cannot be blank takes `@NullOrNotBlank`. Use `@Valid` and form validation support on resources — not Spring MVC validators.
- **Javadoc**: Public contracts in `*-contracts` in **English**. Avoid HTML `<p>` in Javadoc; use extra `*` lines or `{@code}` / `{@link}`. Resources: short **English** class summary where it helps.

### Quality and security

- **Spring versions**: Root `pom.xml` (`spring.version`, `spring-security.version`, `jersey.version`).
- **JAX-RS resources**: Call **services** only, not DAOs. No embedded business rules or direct mail sends; use service APIs. Prefer constructor injection and minimal visibility.
- **Exceptions & UX**: Domain failures → `RydenException` + message keys; Jersey **`ExceptionMapper`s** under `webapp.exception.mapper` must not expose raw `Throwable#getMessage()` to clients (i18n keys / structured error DTOs).
- **SQL / queries**: Use parameterized JPQL or native SQL with **bound parameters** (named or positional); never concatenate user input into queries.
- **N+1 queries (strictly prohibited)**: Never return a `List<entity>` from a DAO and let callers trigger per-row lazy loads on LAZY associations. DAO methods that return a list of entities must pre-hydrate every association the known caller chain will navigate — typically via `JOIN FETCH` in JPQL, or ID-page + `IN` fetch / DTO-native projections (see **Pagination**). FK-only convenience accessors like `Reservation#getCarId()` / `#getRiderId()` are safe and need no fetch; property navigation across a non-FK association (`car.getOwner()`, `carModel.getBrand()`, …) is not. The fix belongs in the DAO; services and resources must not work around it. Existing pattern examples: `findReservationsWithOverdueRefundProof` in `ReservationRefundProofJpaDao`, and `loadReservationCardsByIdNativeQuery` in `ReservationJpaDao`. Locking the listed rows one by one (`findForUpdate`, see **Pessimistic locks**) is one `SELECT … FOR UPDATE` per row on purpose, not an N+1: the refresh keeps the associations the list already fetched in that transaction, so the list has to fetch them (`CarDao#findCarsByModelIds` brings each owner for the catalog mails).
- **Logging**: see **Logging** below (`logback/logback-prod.xml` in production, `logback-local.xml` locally).
- **Style**: `final` where appropriate, private constructors on utility classes, immutable DTOs/criteria where practical; avoid magic numbers — read limits from `application.properties` (documented JVM fallbacks only where needed, e.g. `AppPaginationProperties`).
- **Constructors (Effective Java)**: At most **one public constructor** per class. Do not overload constructors — use **static factories** (`of`, `forUpload`, `denied`, `wrapping`, …) or a **builder** when several creation shapes exist. JPA entities may keep a **package-private** no-arg constructor for Hibernate plus a single public constructor (or static factory) for application code. Spring beans: one `@Autowired` constructor only.
- **Comments**: English only; remove obsolete chatty notes.

### Dependency management

- Versions in root `pom.xml` `<dependencyManagement>`; module POMs omit repeated versions.
- Internal modules: `${project.version}` for siblings.

### Git

- Never run `git commit` or `git push` unless the user explicitly asks for it. Asking for a commit message is not asking to commit: draft it only.

### Testing

- **Test method names**: **`testFunctionName`** — camelCase, must **start with `test`**, then descriptive tail (e.g. `testRegistersUser()`). No `should…`, BDD prose, snake_case, or names without the **`test`** prefix.
- **One behavior per test**: Prefer a single clear behavior per `@Test`; when both return value and DB state matter, split into focused tests rather than asserting everything in one method.
- **Unit tests**: JUnit 5 + Mockito (`services`, `models`). Skip tests that only mirror a one-line delegate.
- **DAO integration tests** (`*JpaDaoTest`, `DaoIntegrationTestSupport`): After a **write** (`create*`, `update*`, `delete*`), call **`em.flush()`** when using JPA in the same transaction, then assert with **`JdbcTemplate`** / SQL fixtures — **never** verify persistence only via another method on the **same** DAO (e.g. `createCar` + `getCarById`) and avoid asserting writes solely with **`em.find`** (first-level cache). For ordered reads with fixtures, optional ground-truth `ORDER BY` via `JdbcTemplate`.
- **No interaction verification**: No `verify`, `verifyNoInteractions`, `never()`, `times()`, `InOrder`, captors for call wiring.
- **Do not emulate verify**: No counters or collector lists whose sole purpose is call counts.
- **Matchers**: Do not use `Mockito.anyLong()` (or `any*()`) as the **value** inside `when(...)` — use fixed literals.
- **Strict Mockito**: Remove unused stubbings (`UnnecessaryStubbingException`).

#### Frontend (`frontend/`, Vitest)

- **What to test**: the SPA's business logic (client validation, filters, pricing previews, reservation actions) with unit tests, and its agreement with the API with contract tests in `*.contract.test.ts`: alignment with `openapi.yaml`, hypermedia (`Link`, `X-Total-Count`, URN resolution under `/paw-2026a-08/api`), JWT, multipart, and i18n `es`/`en` parity.
- **Unit helpers**: no real network; mock `fetch` when needed (e.g. `dateFormat.test.ts`, `navActive.test.ts`).
- **AAA**: each `it` with `// 1.Arrange`, `// 2.Act`, `// 3.Assert` (or `// 2.Act / 3.Assert` when applicable).
- **Names**: prefix `test` + behaviour (`testParseLinkHeaderReadsNextAndLastRels`).

### Frontend SPA conventions

- **Stack**: React 18, TypeScript, Vite 5, React Router 6 (`basename` from `appBasePath()`), TanStack Query, Zustand session, Bootstrap / react-bootstrap, i18next, Flatpickr.
- **Layout** (`frontend/src/`):
  - `api/` — `HypermediaClient`, JWT helpers, vendor MIME types, URI/URN resolution, contract tests
  - `features/` — domain slices (`admin`, `auth`, `browse`, `owner`, `profile`, `reservations`)
  - `components/` — shell (`Layout`, `NavBar`, `RequireAuth`) + shared `ryden/*` UI kit
  - `router/`, `routes/` — `AppRouter`, `paths.ts`, nav helpers
  - `session/` — Zustand store + session client
  - `i18n/`, `styles/` — locales + `ryden-theme.css` / component CSS (`styles/components/*.css`, imported in a fixed order from `main.tsx` because the cascade depends on it)
- **Hypermedia**: navigate via DTO `links` with `HypermediaClient.follow()` (**`frontend/src/api/client.ts`**). Never invent API URLs from bare IDs.
- **API discovery**: on boot, **`frontend/src/api/apiDiscovery.ts`** loads `GET /api/` (`ApiIndex`) and caches top-level `links` (including `config` for **`clientConfig.ts`**). Its `resources` describe every path of the API (`ApiIndexDto`: query params, body and response MIME types, multipart parts), and `ApiIndexHttpTest` compares them with the annotations of the controllers, so a new endpoint goes there too. Feature code should follow those links rather than hardcoding `/paw-2026a-08/api/...` paths.
- **MIME types**: always versioned vendor types from `mediaTypes.ts` (`application/vnd.paw.*.v1+json`; a collection has its own, `application/vnd.paw.<item>.list.v1+json`, because an array is not the structure of its item). Never use bare `application/json` for API resources.
- **Feature modules**: pages, hooks, `api.ts`, `types.ts`, routes, and `i18n.ts` live with the feature; shared interaction UI under `components/ryden/`.
- **SPA routes**: English path shapes in `routes/paths.ts` (aligned with legacy URL shapes for mail CTAs and bookmarks).

### Message keys

Domain / validation exception copy: **`exception-messages.properties`** (+ `_es`), consistent with **`MessageKeys`**.

### Application properties

- **Main**: `webapp/src/main/resources/application/application.properties` — uploads, validation, pagination, reservation timing, JWT, OTP limits, `app.scheduler.*` crons/zones. The port and the context path come from Jetty (`webapp/pom.xml`) and the WAR name.
- **Profiles**: `application/application-local.properties`, `application/application-deployed.properties` (examples in folder); secrets not committed.
- **Mail**: `mail/config/emailconfig.properties`, `mail/config/javamail.properties` under `webapp/src/main/resources/mail/`.

### Key services and DAOs (orientation)

- **User**: `UserService` / `UserDao`.
- **Car & availability**: `CarService` / `CarDao` (rows, status, locks, the owner's cards), `CarSearchService` / `CarSearchDao` (public browse, similar cars, market prices), `CarExhaustionService` (the daily sweep of the cars left without days to offer) and `CarAvailabilityService` / `CarAvailabilityDao`. These DAOs and `FavCarDao` build `CarCard`s only through the package-private `CarCardAssembler` (one `JOIN FETCH` plus a batch cover lookup per page). No DAO injects another: what several of them need for a page of cards is one batch query in a package helper (`CarFromPrices`, `CarCoverPictures`), so the page costs a fixed number of queries; shared SQL fragments live in `CarQueries`.
- **Reservation**: `ReservationService` (and related workflow/pricing services) / `ReservationDao` (rows, locked writes and lists), plus one DAO per read-only query family: `ReservationCarStatsDao` (a car's figures), `ReservationNotificationDao` (reservations due for a scheduled email or step; the locked `claim*` writes stay in `ReservationDao`) and `ReservationRefundProofDao` (owed refund receipts). Shared JPQL fragments live in the package-private `ReservationQueries`. The access check, the chat and the receipts read the reservation with `findReservationReusingLoaded`, once per request, and tell the participants apart with `Reservation#isRider` / `#isOwner` / `#isParticipant`; mail sent after the transaction closes needs `getReservationById`, which always fetches its associations.
- **Email & verification**: `EmailService` (the one mail service: it sends after the commit), `EmailVerificationService`, `PasswordResetService` and related DAOs.
- **Images**: `ImageService` / `ImageDao` (also the reduced copies in `image_variants`, built by `ImageResizer` on upload and served with `?size=thumb|medium` on each image URN; images uploaded before them have none and are served whole), `CarPictureService` / `CarPictureDao`.
- **Reviews / favorites / location**: matching `*Service` / `*Dao` pairs under the same feature packages.

## Logging

Use SLF4J 2 (not Log4j or `java.util.logging`):

```java
private static final Logger LOGGER = LoggerFactory.getLogger(ClassName.class);
```

**Always use the fluent API** — do not call `LOGGER.debug(…)`, `LOGGER.info(…)`, etc.:

```java
// DEBUG — routine trace, expected no-ops, swallowed parse/IO fallbacks
LOGGER.atDebug().addArgument(userId).log("Verification-code request for user id={} with an active code (no-op)");

// INFO / WARN / ERROR — same pattern with atInfo / atWarn / atError
LOGGER.atInfo().addArgument(user.getId()).log("Email verified for user id={}");
LOGGER.atError().setCause(e).addArgument(reservationId).log("Failed to send reservation confirmation email (reservation id={})");
```

Rules:

- Placeholders `{}` in `.setMessage(…)` / `.log(…)`; bind values with `.addArgument(…)` — never concatenate into the message string.
- A log carries an id (`userId`, `reservationId`, `carId`), never personal data: no email address, name, phone, CBU or code. With no id at hand, it only says what failed. An SMTP exception quotes the recipient, so `MailDispatchSupport` rethrows it with the address redacted; never log or chain the original.
- When a `catch` block continues after logging, attach the throwable with `.setCause(ex)` so the stack trace is preserved.
- `.log()` at the end actually emits the event; nothing is written before that call.

## Transactions

Every public service method that touches the database has `@Transactional` (`org.springframework.transaction.annotation.Transactional`). The exceptions say why in their Javadoc: `@Async` mail senders, in-memory helpers, scheduled sweeps that commit each row in `REQUIRES_NEW`, and the methods that commit an attempt before checking a code (see **One connection per request**). Read-only methods: `@Transactional(readOnly = true)` (Hibernate then skips the automatic flush; PostgreSQL does not reject a write there, so never put one in such a method).

With JPA, transactional boundaries also control **dirty checking** and **auto-flush**: a `@Transactional(readOnly = true)` method must not rely on persisted mutations from that method — use a writable transaction when the entity state should commit.

**Dirty checking for writable transactions**: Any Spring `@Transactional` method that is **not** `readOnly = true` and that **writes or updates JPA-mapped domain rows** must persist those changes through Hibernate **dirty checking** (or entity lifecycle): load managed entities (`em.find`, navigable associations, or results of managed queries), mutate fields or collections (or use `em.persist` / `em.remove` for inserts and deletes), and rely on flush at commit. Do **not** use bulk JPQL `UPDATE`/`DELETE` or native `executeUpdate()` against entity-backed tables as the default way to change domain state; deviations require an explicit **PR justification**. Service beans stay free of `EntityManager` — they satisfy this rule by delegating to DAOs whose writable operations follow it. Methods with writable `@Transactional` that perform **no JPA persistence** (e.g. mail-only `@Async` senders) are exempt.

**Proxy limitation**: Internal `this.someMethod()` calls skip the proxy and ignore `@Transactional`. Only external calls through the proxy apply. Annotate public service methods individually; do not rely on class-level + internal delegation.

**One connection per request**: never open a transaction (`REQUIRES_NEW`, or `NOT_SUPPORTED` with another transaction inside) while the request has one open. The connection goes back to the pool when each transaction ends (`hibernate.connection.handling_mode` in `WebConfig`), but a transaction opened inside another still takes a second one on top of the first, and with every connection of a pool taken that way the API stalls. When something must stay committed although the operation rolls back, the public service method goes without `@Transactional` and calls one transactional bean after another: each commits and returns its connection before the next opens. That is how an OTP attempt is counted: `OtpAttemptLimiter.registerAttempt` commits before the code is checked (`PasswordResetServiceImpl.matchesResetCode`, `EmailVerificationServiceImpl.verifyEmailAndConsumeCode` with `EmailVerificationCodeConsumer`). A wrong password at sign-in is counted the same way, once the comparison fails (`PasswordLoginServiceImpl.matchesPassword`). `REQUIRES_NEW` per row is for the scheduled sweeps, which have no transaction open.

### PR checks (transactionality)

- Every **public** method in `services/.../*ServiceImpl.java` that touches the database has explicit `@Transactional`.
- Pure reads / normalization: `readOnly = true`.
- Writes, side effects, mail orchestration: `@Transactional` without `readOnly = true`.
- Writable transactions that touch JPA domain state: follow **dirty checking** (see **Dirty checking for writable transactions** above); DAO implementations must not silently reintroduce bulk DML for those rows without PR justification.
- Private helpers are not transactional entry points.
- Any public method **without** `@Transactional` says why in its Javadoc.

## API / resource cross-cutting concerns

### REST URL routing

- **Resource identity on GET**: Identifiers that name the resource being accessed belong in the path as JAX-RS `@PathParam`s (`GET /cars/{id}`, `GET /users/{id}/documents/{documentType}`), not as `@QueryParam`s. Prefer `/cars/123` over `/car-detail?carId=123`.
- **Query params for everything else**: Pagination, sorting, filters, and UI state (`page`, `pageSize`, `sort`, `status`, `role`, `q`, `from`, `until`, `month`, …) stay as query params.
- **Filters name resources by URN**: a filter that points at another resource takes its URN, never a numeric id (`owner`, `rider`, `car`, `recipient`, `reservation`, `neighborhood`, `similarTo`, `favoriteOf`, `excludeCar`, `after`); the controller or its support turns it into an id with `RestUriPaths`, which takes the id only when it is the last segment, and a URN of another collection, or of a resource nested under one of its items (`/users/5/favorites/9` as `owner`), is a `400` `error.invalidUri`. Links the server builds carry these filters already, and the SPA follows them; it never extracts an id from a URN to build a query (`idFromUri` is only for SPA routes).
- **Consistency**: New resources, OpenAPI paths, SPA routes (`frontend/src/routes/paths.ts`), mail CTA URLs, and client `follow()` targets must agree. Canonical API base: `/paw-2026a-08/api` (local Jetty/Tomcat and Pampero). Canonical SPA examples: owner car detail and reservation detail paths in `paths.ts`.
- **Contract source of truth**: [openapi.yaml](openapi.yaml) at the repo root — check it for MIME types, link relations, auth headers, and collection shapes before inventing endpoints.

### Links blocks

Every DTO's `links` is a typed class (`CarLinksDto`, `ReservationLinksDto`, `UserLinksDto`, … extending `ResourceLinksDto`) with one property per relation and the JSON name of `openapi.yaml` (`@JsonProperty("price-insight")`), never a generic map. Each class has its own `*Links` schema in `openapi.yaml` (`CarLinks`, `UserLinks`, …), and `OpenApiContractTest` checks that both name the same relations. A new relation is a new field plus a schema property; an absent one is left out of the JSON.

### Hypermedia collections (embedded teasers vs link-only)

Reference: `openapi.yaml` `info.description`.

#### REST rules for collections and links

- Never embed **another aggregate’s resources** inside a parent (e.g. `user` JSON with a `cars[]` array): each has its own canonical URN and access rules.
- Never leave `links.*` empty or unused while the client builds URLs itself.
- A body names another resource by its **URN**, never a bare id (`carId`).
- The client follows `links.self`; it never builds a URL from an id.

A **paginated primary collection** (`GET /cars`) returning teasers with `links.self` on each row is fine.

#### Two kinds of “N+1”

| Kind | Rule |
|------|------|
| **Persistence N+1** | **Prohibited** — fix in DAO (`JOIN FETCH`, ID-page + `IN`, native DTO). See **N+1 queries** above. |
| **HTTP follow N+1** | **Avoid**: a link-only collection forces one `GET` per `links.self`. Return DTOs with content plus `links.self`. |

#### Decision checklist for new collections

1. **Does each member already have a canonical URN elsewhere?** (car → `/cars/{id}`, review → `/reviews/{id}`)  
   - Return **DTOs with content** that include `links.self` to that canonical URN (pattern B). Do not add new link-only collections (pattern A).

2. **Is the collection the natural home of the sub-resource?** (pictures under car, messages under reservation) → **embedded** OK if each item has `links.self`.

3. **Are items values without their own resource URI?** (bookable segments) → **embedded** only; no link-only migration.

4. **Never** return bare IDs in the collection body — only `Links` (`self` URI) or DTOs that include `links.self`.

#### Pattern A — link-only (not used)

A collection that returns only `Links` and makes the client `GET` each `self`. No endpoint uses it; do not add one.

#### Pattern B — embedded (documented tradeoff)

Body returns DTOs; **each item must include `links.self`** pointing at the canonical item URI. It fits a primary collection, a sub-resource, a catalog or computed values.

| Endpoint | Item MIME (the array adds `.list`) | Why embedded |
|----------|------|--------------|
| `GET /cars` | `car.summary` / `car.private` (admin catalog) | Primary browse/search collection; paginated grids. Similar cars are the `similarTo=<car URN>` filter (`car.links.similar`); a user's favorite cars are the `favoriteOf=<user URN>` filter (`links.favorite-cars`, self or admin only). |
| `GET /reservations` | `reservation.summary` | Reservation hub lists (rider, owner, admin); summaries with `links.self`. |
| `GET /reviews` | `review` | Reviews with content; filters optional (`car`, `recipient`, `reservation`, each a URN), none = every public review; `recipientRole` (`owner` or `rider`) narrows `recipient`. |
| `GET /users/{id}/favorites` | `favorite` | Each favorite is a resource (`/users/{id}/favorites/{carId}`, created by `POST` with the car URN); `?car=<URN>` returns 0–1 items. |
| `GET /cars/{id}/pictures` | `picture` | Gallery sub-resource; metadata + pagination in one response. |
| `GET /cars/{id}/availabilities` | `availability` | The car's current periods; dates and prices needed together. |
| `GET /cars/{id}/bookable-segments` | `bookablesegment` | Computed segments; no per-item REST URI. |
| `GET /reservations/{id}/messages` | `message` | Chat/polling; body needed in list. |
| `GET /brands`, `/brands/{id}/models`, `/neighborhoods` | catalog MIMEs | Small reference catalogues. A model does not exist without its brand, so it lives under it (`brand.links.models`, item `/brands/{id}/models/{modelId}`) and nowhere else: there is no `/models` (one canonical URN per entity), and a model under another brand is a 404. The admin queue is `GET /brands?pendingModels=true` plus each `links.models` with `validated=false`. All three are paginated: a picker that needs the whole list follows `Link: rel=next`. |
| `GET /users` (admin) | `user.private` | Admin roster of the collection itself. |

When adding a collection of **existing canonical resources** referenced from another aggregate, use **pattern B**: DTOs with content and `links.self` to the canonical URN, documented in OpenAPI.

## Spring AOP (enabled in `WebConfig`)

- **`@Async`**: fire-and-forget (e.g. mail). Pass locale/user as arguments; **do not** use `LocaleContextHolder` or `SecurityContextHolder` inside `@Async` (different thread).
- **`@Scheduled`**: recurring jobs.

`@Async` follows the same proxy rule as `@Transactional`: it only applies to **public** methods invoked from outside the bean.

## UI / Visual design conventions

### Background contrast rule

The page sits on the blue ground (`--color-bg` with `--ground-fields`, `styles/theme/base.css`). A card or section rendered directly on it goes in `ry-glass-flat` (white glass, no blur), or in `ry-glass` only where the glass blurs what is behind it (header, filter panel, booking panel, phone booking bar, the home's panels over a photo). A surface nested inside a glass card uses `bg-light`, which the theme maps to `--color-surface-elevated`. New CSS uses the tokens of `frontend/src/styles/theme/tokens.css`, not raw colours.

This applies to React components and CSS under `frontend/` (especially `styles/ryden-theme.css` and feature styles).
