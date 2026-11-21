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

- `api` — the ticket model and the Bukkit events other plugins and feature modules compile
  against. It depends on Paper because its events extend Bukkit's `Event`.
- `paper` — the plugin (`com.minecraftcitiesnetwork.tickers.TickersPlugin`).

## Layout of `paper` (`com.minecraftcitiesnetwork.tickers`)

| Package | Holds |
|---|---|
| `config` | Settings records, `ConfigFiles` (never rewrites an operator's file), the hand-read help menu |
| `message` | `MessageKeys` (generated) and the message loader |
| `storage` | MariaDB, MyBatis mappers, the row records, `TicketTransitions`, `TicketRepository`, `ProfileStore` |
| `ticket` | `TicketService` (async, publishes events), result types, description rules, `CreditPolicy` |
| `stats` | Staff stats, the leaderboard and the history of finished tickets |
| `shop` | Shop points: balances, purchases, adjustments and the ledger |
| `type` | The sealed `TicketType` with `HelpType` and `ReportType` |
| `name` | `NameResolver`: names are looked up, never stored on tickets |
| `network` | Redis: presence, `AwayTracker`, the cross-server event bus, and `EventDelivery` |
| `player` | Staff effects, join and quit handling, the presence heartbeat, `DutyDelivery`, tiers, and moving staff between servers (`Mover`, `ReturnService`, `ArrivalListener`) |
| `sweep` | `NetworkSweeper` and the pure `SweepPlanner`: holds, reminders, requeues, duty expiry |
| `duty` | `DutyService` and `DutyCache`: staff going off duty for a set time |
| `collab` | `CollaborationService` (transfer, helpers, escalation) and `MentorService` |
| `dialog` | Pure dialog models and builders, plus `DialogRenderer` and the dialog flows |
| `command` | `/ticket`, `TicketReplies`, `StatsReplies`, `Permissions` |

## Rules that are easy to break

- **Only `TicketTransitions` changes a ticket's stage.** Each change is a conditional
  `UPDATE … WHERE stage = <expected>` inside one transaction, and the row count decides who won.
  The same transaction keeps the stage's own tables in step. `StageAgreement` (test helper) checks
  that after every transition: extend it when you add a stage table.
- **Transactions run at READ COMMITTED** (`MariaDatabase.openSession()`). Do not change this:
  under MariaDB's default snapshot isolation a lost race throws "Record has changed since last
  read" instead of matching no rows. `twoConcurrentClaimsOnOneTicketHaveExactlyOneWinner` repeats
  25 times to catch it.
- **Publish an event only when the change won.** That is what makes an event happen once on the
  network. `TicketService` and `CollaborationService` do this for what people do, `NetworkSweeper`
  for what time does, and `DutyService` for duty; do not publish from anywhere else.
- **A change that adds handler rows without moving the stage locks the ticket first**
  (`TicketMapper.lockStage`, used by `transfer` and `joinAsHelper`). Otherwise a finish running
  at the same time would not see the new row, and would leave an active handler on a finished
  ticket.
- **Staff are moved with transfer packets, not a proxy.** `Mover` writes where they should end
  up to Redis (`Arrivals`), then sends their client to the other server, whose `ArrivalListener`
  teleports them a tick after they join. Every server needs `accepts-transfers=true` in
  `server.properties` and must be listed in every server's `network.yml`.
- **Staff are offered the way back, never moved back.** The return point is saved before a
  ticket first moves them (`saveIfAbsent`) and cleared when they claim their next ticket.
- **The actor's own server handles the actor.** A command starts or stops effects for the player
  who ran it. `EventDelivery` does it only for staff who did nothing themselves: the new lead of
  a transfer (`handlingStarted`) and anyone released (`handlingEnded`, from the `released` data).
- **Every server runs the sweeper** (every 5 seconds), so anything it does must be a conditional
  change: a stage change through `TicketTransitions`, `claimNotice` for a reminder,
  `deleteIfExpired` for duty. Never "read, decide, then write unconditionally".
- **Act on absence only when `Presence.settled()`**, not `healthy()`. After Redis restarts,
  presence is empty until every server's next heartbeat, and everyone would read as away.
  `settled()` waits 60 seconds after reconnecting.
- **How long someone has been away is kept in Redis** (`AwayTracker`), not per server, so all
  servers agree when the debounce (`away-debounce-seconds`) has passed. A server switch is a few
  seconds of absence and must stay under it.
- **Duty changes are not ticket events.** They travel as `DutyMessage` on the same Redis channel,
  marked `"kind":"duty"`. `DutyCache` must be the first duty listener, so everything after it
  sees the new state.
- **The row records are package-private to `storage`.** Anything that reads or writes them lives
  there and hands out domain types (`Ticket`, `Profile`) with `Optional`, never `null`.
- **Whatever a player typed is never parsed as MiniMessage.** Use `MessageContainer.value(...)`,
  or `Component.text(...)`. Only the server owner's own templates (messages.yml, help-menu.yml)
  are parsed.
- **Times are stored in UTC** by `UtcInstantTypeHandler`. Servers may run in different time
  zones; never compare or store a time through anything that uses the JVM's default zone.
  `TimeZoneTest` guards it.
- **A new setting must not break an older settings file.** Give it a default in the record's
  compact constructor rather than `@Required` (see `credit-mode`). `@Required` is only for keys
  that existed in the first released file.
- **Credits are written when a ticket finishes** (`TicketTransitions.close` and `reject`), in the
  same transaction as the stage change, and stats and points are read from them. Do not work
  credits out later from handler rows: changing `credit-mode` must not rewrite old stats.
- **Points never touch stats.** A balance changes only together with a `PointLedger` row, in one
  transaction, and spending is a conditional debit.
- **No player feedback.** Players are never asked to rate anything. Do not add a rating step.
- **Command names are plain words** (`stats`, `top`, `reset`). Never abbreviations.
- **Message keys cannot be `on` or `off`.** YAML reads them as true and false. Use `now-on`.
- **Messages:** add the line to `messages.yml`, then run `python3 tools/generate-message-keys.py`.
  `MessageKeysTest` fails the build if the two disagree or a message does not parse.
- **Permissions:** add the constant to `Permissions` and declare it in `paper-plugin.yml`.
  `PermissionsDeclaredTest` fails the build otherwise.
- **Migrations:** add the `V<n>__name.sql` file *and* its `MigrationStep` in
  `TickersSchemaMigrator`. Add new tables to `AbstractDatabaseTest`'s truncate list.
- **Server-only classes hold no rules.** `DialogRenderer`, the `*Dialogs` flows, `Handling`,
  `TicketCommand` and `TickersPlugin` cannot run under a test. Put decisions in the builders,
  `TicketReplies`, `StaffEffects` or the service, which can.
- **Shading:** every bundled library is relocated in `buildSrc/…/tickers-shared-relocation`.
  Gson, SLF4J and `net.kyori:option` are excluded in `paper/build.gradle.kts` because Paper
  provides them. After adding a library, check `jar tf` shows nothing unrelocated.

## Adding a ticket type

1. A class implementing the sealed `TicketType`, added to its `permits` list and to `TicketTypes`.
2. A migration for its details table.
3. Its messages, including `<id>.already-open`.
4. A `types.<id>` block in `settings.yml` for its cooldown.

The compiler then points at every `switch` that must handle it.

## Running two test servers

Used for the checks in `docs/verification/`.

```
docker run -d --name tickers-db -e MARIADB_ROOT_PASSWORD=root -e MARIADB_DATABASE=tickers \
  -e MARIADB_USER=tickers -e MARIADB_PASSWORD=tickers -p 33306:3306 mariadb:11.7
docker run -d --name tickers-redis -p 36379:6379 redis:7.4
./gradlew :paper:runServer        # first server, in paper/run
```

In `paper/run/plugins/Tickers/`, point `database.yml` at `mariadb://localhost:33306/tickers` and
`network.yml` at `redis://localhost:36379`, and list both servers under `servers`. For the second
server, copy `paper/run` to `paper/run-b`, change its `server-port` and its `server-id`, and start
it with the same jar.

## Conventions

- Follow the paper-plugin-playbook skills (code-style, configuration, database, localisation,
  commands, threading, modules, testing).
- Public methods never return `null`: use `Optional`. MyBatis `…Entity` records are the one
  exception and stay package-private to `storage`.
- Only UUIDs are stored. Names are looked up when shown (`NameResolver`).

## Status

- Piece 1 (core) is built. Live checks: `docs/verification/piece-1-core.md`.
- Piece 2 (stats and shop) is built. Live checks: `docs/verification/piece-2-stats-and-shop.md`.
- Closing a ticket finishes it as `RESOLVED`. Resolving and rejecting earn shop points.
- Piece 3 (resilience) is built. Live checks: `docs/verification/piece-3-resilience.md`.
- Piece 4 (collaboration) is built. Live checks: `docs/verification/piece-4-collaboration.md`.
  Almost all of it needs two staff and two servers, so it is mostly unverified live.
- Staff tiers are in `tiers.yml`, lowest first. The three shipped tier permissions default to
  `false`, so operators are in no tier until given one. Mentors are set with `/ticket mentor`.
- Tuning holds: `hold.grace-seconds`, `hold.notice-seconds` and `away-debounce-seconds` in
  `settings.yml`. The sweep interval and the settle time are constants (`SWEEP_TICKS`,
  `RedisPresence.DEFAULT_SETTLE`).
