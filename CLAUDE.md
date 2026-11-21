# Tickers

Network-wide support tickets for Paper servers that share one MariaDB database and one Redis.

- **Requirements:** `REQUIREMENTS.md`
- **Design spec:** `docs/superpowers/specs/2026-11-19-tickets-design.md`
- **Plans:** `docs/superpowers/plans/` (five pieces, built in order)

## Build

- Java 25, Paper 26.3, Gradle wrapper 9.3.0.
- `./gradlew build` — everything, including Checkstyle.
- `./gradlew test` — every module's tests.
- `./gradlew :paper:test --tests "<pattern>"` — one class. Check the result count: a pattern that
  matches nothing still reports success.
- `./gradlew :paper:runServer` — a live Paper 26.3 test server.
- **Docker must be running** for the database and Redis tests (Testcontainers). They fail, not
  skip, without it.

## Modules

- `api` — ticket types and Bukkit events other plugins and feature modules compile against.
- `paper` — the plugin (`com.minecraftcitiesnetwork.tickers.TickersPlugin`).

## Conventions

- Follow the paper-plugin-playbook skills (code-style, configuration, database, localisation,
  commands, threading, modules, testing).
- Public methods never return `null`: use `Optional`. MyBatis `…Entity` records are the one
  exception and stay package-private to `storage`.
- Only UUIDs are stored. Names are looked up when shown (`NameResolver`).
