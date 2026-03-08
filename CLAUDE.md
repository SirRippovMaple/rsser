# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Build & Test Commands

```bash
mvn package              # Build + run all tests
mvn test                 # Run tests only
mvn spring-boot:run      # Run locally (set RSSER_ROOT_FOLDER env var)
docker compose up --build  # Build and run in Docker
```

Run a single test class:
```bash
mvn test -Dtest=FeedRotationServiceTest
```

Run a single test method:
```bash
mvn test -Dtest=FeedRotationServiceTest#wrapsCircularly
```

## Architecture

This is a Spring Boot 3.4 app (Java 17) that serves RSS podcast feeds from a filesystem directory tree. Each subdirectory under a configurable root folder becomes one RSS feed.

**Request flow:** HTTP request → `FeedController` → reads `schedule.json` via Jackson → `AudioMetadataService` reads audio file tags → `FeedRotationService` computes which files are currently visible → ROME library generates RSS 2.0 XML with iTunes extensions.

**Rotation model:** Each feed has a cron expression and a start date. The `FeedRotationService` iterates cron triggers forward from `start_date` to now, maintaining a sliding window of the 10 most recent triggers. Each trigger maps to the next file in a circular list. Spring's `CronExpression` (6-field: second minute hour day-of-month month day-of-week) drives the schedule.

**Key design decisions:**
- Feed state is entirely derived from the filesystem + current time — there is no database or persistent state.
- Audio metadata is read on every request (no caching). The `AudioMetadataService` uses JAudioTagger.
- Path traversal is guarded in both `/feed/{name}` and `/audio/{feed}/{file}` endpoints.
- The `schedule.json` `file_order` field is optional; without it, files sort alphabetically.

## Conventions

- Lombok is used throughout: `@Data` on mutable models, `@Getter`/`@AllArgsConstructor` on immutable ones, `@Slf4j` and `@RequiredArgsConstructor` on services/controllers.
- Configuration is in `application.yml` with env var overrides (`RSSER_ROOT_FOLDER`, `RSSER_BASE_URL`, `RSSER_PORT`).
- The Docker build uses a multi-stage Dockerfile (JDK 21 build stage, JRE 21 runtime).
