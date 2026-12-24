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
- `modules/*` — feature modules, each a separate jar the plugin loads from
  `plugins/Tickers/modules/`. See "Feature modules" below.

## Layout of `paper` (`com.minecraftcitiesnetwork.tickers`)

| Package | Holds |
|---|---|
| `config` | Settings records, `ConfigFiles` (never rewrites an operator's file), `BackgroundReload`, the hand-read help menu |
| `message` | `MessageKeys` (generated) and the message loader |
| `storage` | MariaDB, MyBatis mappers, the row records, `TicketTransitions`, `TicketRepository`, `ProfileStore` |
| `ticket` | `TicketService` (async, publishes events), result types, description rules, `CreditPolicy` |
| `stats` | Staff stats, the leaderboard and the history of finished tickets |
| `shop` | Shop points: balances, purchases, adjustments and the ledger |
| `type` | The sealed `TicketType` with `HelpType` and `ReportType` |
| `name` | `NameResolver`: names are looked up, never stored on tickets |
| `network` | Redis: presence, `AwayTracker`, the cross-server event bus, and `EventDelivery` |
| `player` | Staff effects, join and quit handling, `PresenceWriter`, `DutyDelivery`, tiers, and moving staff between servers (`Mover`, `ReturnService`, `ArrivalListener`) |
| `sweep` | `NetworkSweeper` and the pure `SweepPlanner`: holds, reminders, requeues, duty expiry |
| `duty` | `DutyService` and `DutyCache`: staff going off duty for a set time |
| `collab` | `CollaborationService` (transfer, helpers, escalation) and `MentorService` |
| `transcript` | `TranscriptService`: saved ticket chat, written by the chat module |
| (root) | `TicketsApiImpl`, the api for modules and other plugins, and `ModuleManifests` |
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
  Those go through `EventEffects`, which reads what the staff member is handling now before it
  acts: events from different servers can arrive in another order than the changes were made.
  A command ends its own staff member's effects through `EventEffects.ended` too: someone can
  lead one ticket and help on another. `Handling.stopped` is private for that reason, and is
  reached only through the `EventEffects` that `Handling.eventEffects` builds.
- **A staff member joining goes through `EventEffects.joined`**, so that whether they are
  handling a ticket is read in turn with their events, never beside them.
- **What staff effects switched on is noted on the player, not in memory** (`EffectMark`, in the
  player's persistent data). The game saves invulnerability with a player. Effects are undone as
  a player quits and, for everyone online, at the start of `onDisable` (`StaffEffects.leaving`
  both times): a server that stops disables its plugins before it saves its players, and no quit
  reaches the plugin. A server that crashes undoes nothing, so on join the note says what is
  still the plugin's to remove (`StaffEffects.joined`), staff or not. A plugin enabled again
  while the server runs gives effects back to whoever is online (`ProfileListener.alreadyOnline`).
- **When the database cannot say what a staff member handles, they count as handling nothing**,
  on join as well as in `ended`: effects the plugin gave are removed. Only `started` does nothing
  on unknown. What is taken away on a guess comes back with their next join that can be read, or
  with their next ticket.
- **Only a ticket becoming theirs tells staff they are invulnerable** (`StaffEffects.startHandling`).
  A join gives it back without a message (`StaffEffects.joined`), so a server switch mid-ticket
  is silent.
- **A return point is forgotten by its place, not by its owner** (`ReturnPointStore.isStill`,
  `clearIfStill`). A way back whose client never connected waits in Redis for a minute, and by
  then a new ticket may have saved a newer point. Only a new ticket starting forgets whatever
  is saved (`clear`).
- **A Redis write passes over only `JedisConnectionException`.** The subscription reports an
  outage; nothing reports a refused password or command, so anything else is thrown and logged.
  A pipeline does not throw what Redis refused: read each `Response`.
- **Every server runs the sweeper** (every 5 seconds), so anything it does must be a conditional
  change: a stage change through `TicketTransitions`, `claimNotice` for a reminder,
  `deleteIfExpired` for duty. Never "read, decide, then write unconditionally".
- **Act on absence only when `Presence.settled()`**, not `healthy()`. After Redis restarts,
  presence is empty until every server's next heartbeat, and everyone would read as away.
  `settled()` waits 60 seconds after reconnecting. A server that has just started counts them from
  when Redis itself started (`RedisConnection.steadyFor`), so a restart of one server opens no
  window. **An entry that is there is believed as soon as presence is `healthy()`**; only a
  missing one waits for `settled()`. Until then: opening is not blocked for want of staff,
  `/ticket next` tries owners known to be online first and those presence cannot answer for
  after them (a batch of 20 it answers for nobody in is tried at once, not after reading the
  whole queue), escalation lists only staff already reported, and nothing is put on hold.
- **The Redis user must be allowed to run `INFO` (`+info`).** A server that has just started asks
  Redis how long it has been running. If Redis refuses, or leaves the uptime out, the server logs
  one INFO line and waits the full settle time before it trusts absence, as after a reconnect.
- **Ask `Presence.where` before telling anyone "offline", or `Presence.whereAll` for many players
  at once.** They answer `Present`, `Absent` or `Unknown`, and are the one place that combines
  `healthy()`, `settled()`, the entry and whether the read itself worked. Do not rebuild that at
  a call site, and do not take a player missing from `ofAll` for offline: `ofAll` and `of` are
  for "who is here", and list nobody when the read failed. The queue page and `/ticket next` go
  through `whereAll`.
- **`Presence.read` and `Presence.readAll` are the reads, and they say when they failed**
  (`Optional.empty()`). `of`, `ofAll`, `where` and `whereAll` are built on `read`; `all` and
  `knownUnstaffed` on `readAll`. A new `Presence` implements `read` and `readAll`, not those.
- **Ask `Presence.knownUnstaffed` before refusing anything for want of staff.** It is true only
  when presence is `healthy()` and `settled()`, the read worked, and nobody in it is staff on
  duty. Do not rebuild that from `all()`, which lists nobody when the read failed.
- **`TicketsApi.offlineStaffLastOn` counts everyone as offline while presence cannot say.** That
  errs towards notifying someone twice, never towards missing them, and is meant.
- **A ticket is handed only to someone presence says is staff.** Presence is the only thing that
  knows who is staff on another server, so with no entry for the target a transfer is refused
  (`TransferResult.Unavailable`), never let through on the duty check alone.
- **Presence is written only through `PresenceWriter`**, from the main thread. It keeps each
  player's latest state and writes in batches on its own thread, so a quit never lands before
  its join. Only a join takes a player from another server: a heartbeat or duty change is
  written only while the player is absent or already recorded here (`Presence.refreshAll`), and
  a quit removes them only while they are recorded here (`removeFrom`). Do not add an
  unconditional write or delete. The joins, refreshes and quits of one batch are three writes,
  each guarded on its own (`PresenceWriter.step`): a write Redis refuses must not skip the ones
  after it, or a quit in that batch is lost.
- **The heartbeat (`HEARTBEAT_TICKS`, 5 seconds) must stay well inside the away debounce.** It
  is what puts right a presence write that was lost or arrived late.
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
- **Background work goes through `LoggedTasks`** (`supply`, `run`, `watch`, `guard`), never a bare
  `execute` or `supplyAsync`. It logs a failure where it happens, once per run of failures, and
  fails the future with a `LoggedFailure`. A handler at the end of a chain calls
  `LoggedTasks.logUnlessLogged`, which logs only what nothing has logged yet: a failure in what
  was done with a result.
- **Server-only classes hold no rules.** `DialogRenderer`, the `*Dialogs` flows, `Handling`,
  `TicketCommand` and `TickersPlugin` cannot run under a test. Put decisions in the builders,
  `TicketReplies`, `StaffEffects` or the service, which can.
- **Shading:** every bundled library is relocated in `buildSrc/…/tickers-shared-relocation`.
  Gson, SLF4J and `net.kyori:option` are excluded in `paper/build.gradle.kts` because Paper
  provides them. After adding a library, check `jar tf` shows nothing unrelocated.

## Feature modules

Each is optional, and does nothing but log one INFO line when the plugin it needs is missing.

| Module | Needs | Config (in `modules/<name>/`) | What it does |
|---|---|---|---|
| `namebook` | Namebook | none | Looks names up through Namebook first; Tickers' own profiles are the fallback |
| `placeholders` | PlaceholderAPI | `config.yml`: refresh interval | `%tickers_waiting%`, `%tickers_my_total%`, `%tickers_top_1_name%` and friends |
| `webhooks` | nothing | `config.yml`: webhooks and JSON templates | Posts ticket events to Discord webhooks |
| `notifications` | PlayerNotifications 1.5+ | `config.yml`: wording, new-ticket expiry | Six notification categories people set their own channels for |
| `chat` | CarbonChat | `config.yml`: prefix, command, wording | A private chat per handled ticket, saved as its transcript |
| `fireworks` | packetevents | `config.yml`: the firework | A packet-only firework for staff credited with a resolved ticket |

Rules for modules:

- **Build:** a module applies `id("tickers-module")`, which makes everything the plugin ships
  `compileOnly` and relocates exactly as the plugin does. Add its name to `settings.gradle.kts`
  and to `moduleNames` in `paper/build.gradle.kts`, which installs it for `runServer`.
- **The entry class names no type of the optional plugin.** Those live in one binding class
  (`NamebookBinding`, `TickersExpansion`, `PnBinding`, `CarbonBinding`, `PacketFireworks`), reached
  only after `isPluginEnabled`, inside `catch (LinkageError)`. The rules live behind a small
  interface of the module's own (`NotificationPort`, `ChatPort`, `FireworkShow`), so they test
  without the other plugin.
- **The other plugin must also be in `paper-plugin.yml`** under `dependencies.server` with
  `required: false` and `join-classpath: true`, or the module cannot see its classes.
- **Every module's tests call `ModuleManifests.assertValid`.** A wrong manifest fails silently:
  the loader logs a warning and skips the module.
- **Modules talk to the plugin through `TicketsApi`** (`plugin.api()`), never its internals,
  apart from `ConfigFiles`, `BackgroundReload` and `Permissions`.
- **A module's `reload` is called on the main thread**, so it reads its file through
  `BackgroundReload`: read off the main thread, put in force on it, one reload at a time in the order asked.
  It is handed `dataFolder()` on the main thread: the module may be shut down by the time the file is read.
- **A module's tests see the plugin's test fixtures** (`paper/src/testFixtures`), such as
  `RecordingLog` and `Await`. Put a helper there, not in the plugin's main code, when modules need it too.
- **Every server sees every ticket event**, so a module that does something outside the game
  must pick one server to do it: the one the event happened on (`isLocalOrigin()`, used by
  webhooks), the one each recipient is on or was last on (`RecipientRouter`, notifications), or
  the one the sender is on (transcripts).
- **Nobody online is pushed a notification for what a live message just told them.**
  `EventDelivery` already writes to their chat. `TicketNotifier.toPeople` pushes only to people who
  are offline, and puts how a ticket ended in an online owner's inbox as read (`NotificationPort.keep`).
  New tickets still go to online staff, for the Discord DM, so `chat` stays out of the suggested
  `tickers-new` channels. "Escalation needed" has no live message, so it is pushed to everyone.
- **The chat module's member lookups are retried until they work** (`MembershipListener`, after
  1 second, doubling to 60). A retry stays conditional (the player is still here, no newer lookup
  is back), and `ChatModule.shutdown` must call `close()`, which cancels those waiting.
- **`/ticket reload` reloads the modules marked `reloadable: true`.** `chat` and `namebook` are
  not: CarbonChat registers a channel's command and prefix once.

**Notification defaults.** PlayerNotifications reads default channels only from its own
`delivery-defaults.yml`. On every start the notifications module writes a ready-made snippet to
`plugins/Tickers/modules/notifications/defaults/delivery-defaults.yml` (Discord DM for
new tickets, chat and Discord DM for escalations, chat for the rest). Copy its entries into
`plugins/PlayerNotifications/delivery-defaults.yml` and reload that plugin.

**The importer** for the old ratings data is in `importer/`, which git ignores. Never commit it.
Run it with `./gradlew -p importer run --args="..."`; see its README.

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

- **Released as 1.0.0** (1 December 2026) and running in production. Every live check in
  `docs/verification/` passed.
- Releases: set the version in `gradle.properties`, commit, push, then publish a GitHub release
  tagged with the bare version (`1.0.1`, no `v`). `build.yml` attaches the jars to the release and
  `deploy.yml` publishes `com.minecraftcitiesnetwork:tickers-api` to
  `maven.minecraftcitiesnetwork.com`. Then open the next `-SNAPSHOT`.
- Piece 1 (core) is built. Live checks: `docs/verification/piece-1-core.md`.
- Piece 2 (stats and shop) is built. Live checks: `docs/verification/piece-2-stats-and-shop.md`.
- Closing a ticket finishes it as `RESOLVED`. Resolving and rejecting earn shop points.
- Piece 3 (resilience) is built. Live checks: `docs/verification/piece-3-resilience.md`.
- Piece 4 (collaboration) is built. Live checks: `docs/verification/piece-4-collaboration.md`.
- Staff tiers are in `tiers.yml`, lowest first. The three shipped tier permissions default to
  `false`, so operators are in no tier until given one. Mentors are set with `/ticket mentor` (a dialog) or
  `/ticket mentor add|remove|list`.
- Piece 5 (integrations) is built. Live checks: `docs/verification/piece-5-integrations.md`.
  Every module has run against its plugin in production.
- Transcripts: `/ticket transcript <id> [page]`, and a button on finished tickets in the history.
- The fixes for the first review (issues #1 to #16) are built. Live checks:
  `docs/verification/review-fixes.md`.
- The fixes for the review of that work (pull request #17's review) are built too, with their
  live checks in the same file.
- Tuning holds: `hold.grace-seconds`, `hold.notice-seconds` and `away-debounce-seconds` in
  `settings.yml`. The sweep interval and the settle time are constants (`SWEEP_TICKS`,
  `RedisPresence.DEFAULT_SETTLE`).
