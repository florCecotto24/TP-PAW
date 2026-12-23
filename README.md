# PAW — Ryden

Car rental platform. **Java 21**, **stateless REST** backend (Jersey + Spring) and **SPA** frontend (React + Vite + TypeScript) packaged in a multi-module Maven WAR.

## Prerequisites

- **JDK 21**
- **Maven 3.9+**
- **PostgreSQL** running **before** you start the app (schema / Flyway use the datasource from your active profile). Example check:

  ```bash
  psql -h localhost -U pawdbuser -d paw
  ```

- Adjust host, user, and database to match `application-local.properties` in `webapp/src/main/resources/` (or your own overrides).

Node.js is **not required** on the build machine: the `frontend` module downloads Node v20 via `frontend-maven-plugin`. For isolated SPA development (`npm run dev`), having Node 20+ locally is recommended.

### Environment properties (required)

Startup **requires** a few values that are **not** in the repository: the database, the JWT secret, the OTP pepper, the SMTP password and the public URL. The usual way is a **`.properties`** file (`.gitignore`d), **created from the matching `.example`** in the same directory:

| Profile / use case | File to create | Template |
|--------------------|-----------------|----------|
| Local development (`-Dspring.profiles.active=local`, e.g. `mvn jetty:run` on the webapp module) | `webapp/src/main/resources/application/application-local.properties` | `application-local.properties.example` |
| Deployment (without the `local` profile, e.g. Tomcat on Pampero) | `webapp/src/main/resources/application/application-deployed.properties` | `application-deployed.properties.example` |

Those files hold JDBC settings, SMTP password, JWT secret, OTP pepper, and `mail.app.base.url`, in addition to shared settings in committed `application.properties`. Without those values the Spring context will not start.

The WAR of a clean clone (`mvn clean package`, nothing to edit) also starts without `application-deployed.properties`: give the server the same values as environment variables, or as `-D` system properties with the name of each property. Either of them wins over the file.

| Environment variable | Property |
|----------------------|----------|
| `SPRING_DATASOURCE_URL` | `spring.datasource.url` |
| `SPRING_DATASOURCE_USERNAME` | `spring.datasource.username` |
| `SPRING_DATASOURCE_PASSWORD` | `spring.datasource.password` |
| `APP_SECURITY_JWT_SECRET` | `app.security.jwt.secret` |
| `APP_SECURITY_OTP_PEPPER` | `app.security.otp.pepper` |
| `MAIL_SERVER_PASSWORD` | `mail.server.password` |
| `MAIL_APP_BASE_URL` | `mail.app.base.url` |

The WAR packages `application-deployed.properties` (Tomcat on Pampero reads it from `WEB-INF/classes`, which is never served) and excludes `application-local.properties`. Whoever builds the delivery WAR must set a strong `app.security.jwt.secret` and a different, equally strong `app.security.otp.pepper` (at least 256 random bits each) in their `application-deployed.properties` (or in the variables above); without either of them, or with one shorter than 32 bytes or containing `change-me`, the application does not start.

## Build and run (from repository root)

```bash
mvn clean install
```

Or, for a quicker local backend + SPA on one port:

```bash
mvn install -DskipTests
mvn jetty:run -pl webapp
```

`jetty:run` takes the other modules from the local Maven repository, so run the first command again after changing any of them.

`mvn compile` / `mvn package` build the frontend (`npm ci` + `npm run build` in the `frontend` module) and package `frontend/dist/` into the WAR. The SPA **Vite `base` is always `/paw-2026a-08/`** (same WAR for Pampero and local Tomcat/Jetty). **Jetty** serves a merged tree at `webapp/target/webapp-composite/`; run `compile -pl webapp -am` before `jetty:run` so hashed bundles match `index.html`. Hashed Vite assets are **not** stored under `webapp/src/main/webapp/public/` in git.

**JVM options** (Spring profile + test Logback), same as configuring **VM options** in your IDE when you run Jetty/Tomcat:

```text
-Dspring.profiles.active=local
-Dlogback.configurationFile=classpath:logback/logback-local.xml
-Dfile.encoding=UTF-8
```

From a Unix shell at the repo root you can use:

```bash
export MAVEN_OPTS="-Dspring.profiles.active=local -Dlogback.configurationFile=classpath:logback/logback-local.xml -Dfile.encoding=UTF-8"
mvn install -DskipTests
mvn jetty:run -pl webapp
```

Alternatively, deploy the **`webapp`** WAR to **Tomcat**. On Pampero, upload it by sftp as `web/app.war`; it is served at `http://pawserver.it.itba.edu.ar/paw-2026a-08/`. Plain `mvn clean package` already embeds that SPA base.

```bash
mvn clean package -pl webapp -am
# artifact: webapp/target/webapp.war
```

Local Jetty/Tomcat use the **same** context path **`/paw-2026a-08`**. Open `http://localhost:8080/paw-2026a-08/`. The SPA and API share that origin (`/paw-2026a-08/api/…`). For SPA-only iteration, `cd frontend && npm run dev` (Vite `base: '/'`, proxies API to Jetty).

### SPA dev server (optional)

With the backend on `:8080`:

```bash
cd frontend && npm install && npm run dev
```

Vite proxies REST resources to the backend (see `frontend/vite.config.ts`).

## Demo accounts

One account per access level, valid on the deployed application:

| Role | Email | Password |
|------|-------|----------|
| `USER` | `user.ryden.paw@gmail.com` | `ryden.password` |
| `ADMIN` | `fcecotto@itba.edu.ar` | `89kG9tPZhH5jNXq` |

These are Ryden passwords only: they do not open the associated mail inboxes.

## Tests

```bash
mvn test
```

(`mvn clean install` already runs tests unless skipped.)

- Backend: JUnit 5 + Mockito (`services`), HSQLDB (`persistence`)
- Frontend: `mvn test -pl frontend` or `cd frontend && npm test` (Vitest)

## Deployed log files (HTTP)

Logs go to **`LOG_DIR`**, by default `logs/` under the server's working directory; on **Pampero** that is the directory HTTP serves as **`/logs/`**. They roll **daily** by level (same basename for app and platform). Override the basename with **`-DDEPLOY_LOG_BASENAME=...`** if needed (default `paw-2026a-08-webapp`).

| Log | URL pattern (replace `yyyy-MM-dd` with the date) |
|-----|--------------------------------------------------|
| **INFO only** (`ar.edu.itba.paw`) | `http://pawserver.it.itba.edu.ar/logs/paw-2026a-08-webapp-info.yyyy-MM-dd.log` |
| **WARN only** (`ar.edu.itba.paw`) | `http://pawserver.it.itba.edu.ar/logs/paw-2026a-08-webapp-warn.yyyy-MM-dd.log` |
| **ERROR only** (`ar.edu.itba.paw`) | `http://pawserver.it.itba.edu.ar/logs/paw-2026a-08-webapp-error.yyyy-MM-dd.log` |
| **WARN only** (frameworks / libraries, root) | `http://pawserver.it.itba.edu.ar/logs/paw-2026a-08-webapp-platform-warn.yyyy-MM-dd.log` |
| **ERROR only** (frameworks / libraries, root) | `http://pawserver.it.itba.edu.ar/logs/paw-2026a-08-webapp-platform-error.yyyy-MM-dd.log` |

Appenders are defined in `webapp/src/main/resources/logback/logback-includes.xml`.

Base Java package: `ar.edu.itba.paw`.
