# Tickets — Design

**Requirements:** [`REQUIREMENTS.md`](../../../REQUIREMENTS.md). Every `R` number below refers to it.
**Status:** draft for review

## Goal

A support-ticket plugin for a network of Paper servers that share one MariaDB database and one Redis. It covers everything in `REQUIREMENTS.md`:

- the help menu, with a single queue for the whole network;
- the staff workflow, with suspension, transfer, helpers, mentors and escalation;
- grace periods and surviving restarts;
- staff stats and the rewards shop, with points earned for finishing tickets (players are never asked for feedback);
- staff moving between servers without a proxy;
- integrations with player-notifications, Discord webhooks, PlaceholderAPI, CarbonChat (ticket chat and transcripts), packet-based fireworks and Namebook (name lookups).

It is built in five pieces. Each piece gets its own plan. This spec is the design for all of them.

| Piece | Delivers |
|---|---|
| 1. Core | Help menu and reports, queue, claim, drop, close, reject, cancel, status, stats, live alerts, commands, settings, theme |
| 2. Stats and shop | Credits, staff stats, leaderboard, history, points, shop |
| 3. Resilience | Grace periods, restart recovery, removal, duty, suspension |
| 4. Collaboration | Moving staff across servers and the return button, transfer, helpers and mentors, escalation |
| 5. Integrations | Feature modules: `notifications`, `webhooks`, `placeholders`, `chat`, `fireworks`, `namebook` |

---

## 1. Decisions and why

Each decision says why it was chosen and when the reasoning would stop holding, so a later reader can tell a bug from a deliberate trade-off.

**D1. The database is the only source of truth for ticket state.**
- No server keeps its own authoritative copy.
- Every change of stage is one conditional statement, `UPDATE … WHERE id = ? AND stage = '<expected>'`, and the row count decides who won.
- Only the server whose update won publishes the resulting event. So each event happens exactly once on the network, even when every server runs the same job.
- **Multi-statement transactions run at READ COMMITTED.** The conditional update must see what another server has just committed. Under MariaDB's default snapshot isolation, a transaction that reads first and then updates a row changed in the meantime fails with "Record has changed since last read", when the design needs it to match no rows. A race test that repeats 25 times found this.
- *Why:* copies held on several servers would need an agreement protocol between them. A conditional update gives the same guarantee for free.
- *Expires if:* write volume reaches thousands of changes a second, which ticket traffic won't.

**D2. The database itself enforces the "only one" rules.** MariaDB `PERSISTENT` generated columns with `UNIQUE` indexes enforce:
- on `Ticket`: each ticket type's "only one open" rule, through a single `limitKey` (D17). For example, one open help ticket per player (R2.4), and one open report per reporter and reported-player pair (R11.4);
- on `TicketHandler`: one led ticket per staff member (R4.4), one lead per ticket, and no staff member listed twice on the same ticket at once.

Each column holds its key while the row is active and `NULL` otherwise, and `NULL`s never clash.
- *Why:* checking in Java and then writing leaves a race window across servers. A unique index has none.

**D2a. `Ticket` holds the request and its stage; everything tied to one stage lives in its own table.**
- **`Ticket`** holds what every type shares and never changes after opening (type, category, owner, description, origin server, opened time, limit key), plus `stage`. Data only one type has lives in that type's own table (D17), for example `TicketReport`.
- **Stage tables:**
  - `TicketHandler`: who is or was working on it;
  - `TicketHold`: only while on hold;
  - `TicketSuspension`: only while suspended;
  - `TicketResolution`: once finished.
- **Why `stage` stays on `Ticket`:**
  - D1 needs a single row to compare-and-set. If the stage were worked out from which rows exist, servers could see half-finished states and decide differently.
  - The `limitKey` invariant in D2 needs the key and the stage in the same row, because a unique index can only see one row.
- **Why the rest moves out:**
  - every column is meaningful whenever its row exists, so `NULL` never stands for "not that stage yet";
  - the current lead is stored once, in `TicketHandler`, not copied onto `Ticket` where the two could disagree.
- **Cost:**
  - Each change of stage is 2–3 statements in one transaction, and the conditional stage update still decides who wins.
  - Detail and history views join up to four one-to-one tables by primary key.
  - The queue, the busiest query, joins nothing.
- **Invariant kept by code, not by the schema:** a stage's table has a row exactly when the ticket is in that stage, and there are active handler rows only while it's `IN_PROGRESS` or `ON_HOLD`. Every change of stage goes through one `TicketTransitions` class that writes both sides, and an integration test checks that they agree after every transition (section 10).

**D3. Redis carries live events and presence; the database never depends on Redis.**
- **Events:** published as JSON on the `tickets:events` channel. Every server delivers each event to its own online players and fires a matching Bukkit event (`api`) for feature modules. The publishing server delivers locally straight away and ignores its own echo, matched by `serverId`.
- **Presence:** `tickets:presence:<uuid>` holds a JSON `PresenceEntry {server, staff, tier, onDuty}`. It has a 60-second time-to-live, is refreshed every 20 seconds, and is deleted on quit.
- *Why:*
  - Redis is already running for CarbonChat.
  - Polling the database lags and costs queries.
  - Proxy messaging is ruled out by R12.2 and needs a player online to carry it.
- *If Redis is down:* tickets keep working. Alerts reach only the local server, and every job that depends on presence pauses (D6), so nobody is wrongly marked as disconnected.

**D4. Staff are recognised live by permission.**
- A server checks `tickers.staff` on its own players when it delivers an alert, and records the result in presence and in `PlayerProfile.isStaff`.
- There's no list of staff built at join, which meets R15.8.

**D5. Every join is recorded.** The `PlayerProfile` row holds:
- id, name and lower-cased name;
- last server and last seen time;
- `isStaff` and `staffTier`.

It serves:
- reports that name anyone who has ever joined (R11.1);
- names typed into commands without case-sensitivity (R7.5);
- "last server" routing for notifications (R14.7, R14.9);
- offline staff lists, by tier, for notifications and escalation (R2.10, R13.4).

*Limit:* a staff member demoted while offline still shows as staff until they next join.

**D6. One sweeper on every server, all of its updates conditional.**
- `NetworkSweeper` runs every 5 seconds on every server. Each update in it is conditional (D1), so running it everywhere at once is safe, and the winner publishes.
- It handles:
  - putting tickets on hold and taking them off hold;
  - grace-period expiry;
  - off-duty expiry;
  - automatic resume of suspended tickets.
- It runs only while this server's Redis connection is healthy. Presence is meaningless without Redis.
- *Why:* there's no leader election to build or fail over, and the sweeper's queries are indexed and cheap.

**D7. "Away" means absent from presence for longer than a debounce.**
- **Debounce:** `away-debounce-seconds`, default 15.
- **Switching servers (R8.3):** a player who switches server through a transfer packet is absent for a few seconds, so moving between servers never counts as disconnecting.
- **Crashed servers:** a crashed server's players count as away once their presence expires (up to 60 seconds) plus the debounce.

**D8. Cross-server movement uses transfer packets, and Redis records the arrival.**
- **Which servers:** `network.yml` lists every server's `id`, `host` and `port`. Each server must set `accepts-transfers: true` in `server.properties`.
- **Moving:** the server writes `tickers:arrival:<uuid> = {ticketId, targetUuid}` (time-to-live 60 seconds), then calls `Player#transfer(host, port)`.
- **Arriving:** on join, the destination reads the arrival record and teleports the player to the target once they're spawned in.
- *Why:* no proxy is needed (R12.2), and cookies are capped in size and visible to the client.

**D9. Engine: MariaDB.**
- The data is shared by every server, so it needs a server database (`database` skill: "read by another process" means MariaDB).
- The network already runs MariaDB for player-notifications. This design uses native `UUID` columns, `PERSISTENT` generated columns and the MariaDB driver.
- *Expires if:* any server must use Oracle MySQL. That needs a second mapper sub-interface, `BINARY(16)` UUIDs and rewritten generated columns.

**D10. Dialogs are built from pure models.**
- Records such as `HelpMenuModel` and `QueuePageModel` are built by plain, unit-tested classes.
- One `DialogRenderer` turns them into Paper `Dialog`s. It's the only class that touches Paper's experimental dialog API.

**D11. Server-owner-defined content lives in its own config files.**
- `help-menu.yml`, `shop.yml`, `webhooks.yml` and the tier list hold keys the server owner invents, so they're read by hand with `childrenMap()`.
- Everything the plugin itself says is in `messages.yml`.

**D12. Finished tickets are credited to staff when they finish. Players are never asked for feedback.**
- **Resolved:** when a ticket is closed as resolved, one `TicketCredit` row is written for each credited staff member: all handlers by default, or the lead only (R7.7).
- **Rejected:** when a waiting ticket is rejected, one row is written for the staff member who rejected it.
- Stats and points both come from exactly those rows, in the same transaction that finishes the ticket.
- *Why credits are stored and not worked out later:* changing `credit-mode` must not rewrite old stats.
- *Why there are no ratings:* the server owner removed player feedback from scope. Closing a ticket therefore finishes it at once. There's no awaiting-feedback stage, no rating prompt and no satisfaction figure.
- *Accepted risk:* nothing checks that a resolved ticket was really helped, or how quickly it was closed. The server owner chose to have no farming guard.

**D13. Resetting stats doesn't delete anything.**
- `StatsReset(staffUuid, resetTime)` records when a reset happened, and stats only count credits earned after that time.
- History, transcripts and shop points are untouched (R7.16), and the reset leaves an audit trail.

**D14. Points use a balance plus a ledger, in one transaction.**
- Earning, spending and adjusting each update `ShopBalance` and add a `PointLedger` row in the same transaction.
- Spending is `UPDATE ShopBalance SET points = points - ? WHERE staffUuid = ? AND points >= ?`, so a balance can never go negative across servers.

**D15. The modules for optional plugins stay optional.**
- player-notifications, CarbonChat, PlaceholderAPI and packetevents types appear only inside each module's binding class (`modules` skill). The host runs without any of those plugins.
- Two parts the host owns itself:
  - **Webhooks:** they only need the JDK HTTP client, but they're still a module, so server owners who don't want them don't install them.
  - **Transcripts:** the host owns the transcript table and the screens for viewing it. The `chat` module only writes lines, so transcripts can be read even while CarbonChat is missing.

**D16. Name lookups go through one replaceable `NameResolver`.**
- Every place the system turns a typed name into a player, or a player into their current name, calls `NameResolver`:
  - reports;
  - `select`, `remove`, `transfer`, `join`, `duty … <player>`, `mentor …`, `stats`, `reset` and `points`;
  - current names shown in stats, the leaderboard and history.
- The `NameResolver` interface has two methods:
  - `uuidOf(String)`: returns `CompletableFuture<Optional<UUID>>`;
  - `namesOf(Collection<UUID>)`: returns `CompletableFuture<Map<UUID, Optional<String>>>`.
- **Default:** the host's own resolver uses `PlayerProfile`. It's case-insensitive, and it only knows players who joined after the plugin was installed.
- **With Namebook:** the optional `namebook` module replaces the default, through `TicketsApi.nameResolver(NameResolver)`, when the Namebook plugin is installed. Namebook then answers first, and the host's resolver is used for any name Namebook doesn't know.
- *Why:* Namebook already knows players from before this plugin was installed, handles Bedrock (Floodgate) names, and falls back to playerdb.co and Mojang. Making it replaceable keeps Namebook optional.
- `PlayerProfile` stays either way. Namebook doesn't hold last server, staff status or tier (D5).
- **Only UUIDs are stored. Names are looked up when they're shown.** No ticket, handler, credit, resolution or transcript row stores a name. Every screen and message that shows one calls `NameResolver.namesOf` once, for all the UUIDs on that page or message.
  - *Why:* names change, and a UUID never does. A stored copy of a name would freeze an old one, so history, the leaderboard and alerts could disagree after a rename (R7.5).
- **The one place a name is kept** is `PlayerProfile.name`: the player's *current* name, refreshed on every join. It's what the default resolver answers from.
- **Live events** carry the acting player's name in the Redis message, because that player is online at that moment. It's used for that delivery only and never stored.
- **If a name can't be found,** for example a UUID neither `PlayerProfile` nor Namebook knows, the screen shows the first 8 characters of the UUID instead.

**D17. Ticket types are built into the plugin, and adding one later stays cheap.**
- **Category or type?**
  - A *category* is a label from `help-menu.yml`, such as "Question" or "Bug/Exploit". Server owners add these with no code.
  - A *type* brings its own fields and rules, and is code. The plugin ships `help` and `report`. Future types, such as appeals, refund requests, or bug reports with a location, are added to the plugin in a normal release.
- **Not added by modules or other plugins.** There's no public type registry.
  - *Why:* a public registry would make the type interface, a session abstraction and the dialog field model into a contract that other code compiles against. That's a lot of abstraction for something only this plugin needs.
  - *Expires if:* a separate plugin genuinely needs its own ticket type.
- **The shape of a type.** Inside `paper`, `TicketType<D>` is a `sealed` interface with one class per type: `HelpType` and `ReportType`. `D` is the type's own details record. Each type gives:
  - `id()`: a stable lower-case id, stored in `Ticket.type` and used as the cooldown kind;
  - `fields()`: its open-dialog inputs. Each is a text field (key, label, maximum length, lines, required) or a player field (key, label). Player fields are resolved through `NameResolver` (D16);
  - `validate(OpenRequest)`: returns `Valid<D>` or `Invalid(messageKey)`;
  - `limitKey(UUID owner, D details)`: returns `Optional<String>`;
  - `cooldownSeconds(TicketSettings)`;
  - `insertDetails(SqlSessionWrapper, long ticketId, D details)` and `loadDetails(SqlSessionWrapper, long ticketId)`, which returns `Optional<D>`;
  - `describe(D details)`: the labelled lines shown in details, history and alerts;
  - `placeholders(D details)`: used in messages and webhook templates.
- **Why `sealed`:** code that handles every type is written as an exhaustive `switch`. Adding a type then fails to compile wherever it isn't handled yet.
- **What adding a type takes:**
  1. one class;
  2. its details table in a new migration;
  3. its `MessageKeys` and messages;
  4. a `types.<id>` block in `settings.yml`.

  The stage, the queue, the stage-change code, `TicketHandler` and the other stage tables don't change.
- **Lifecycle is shared by every type.** A type adds data and opening rules only. Stages, the queue, claiming, holds, credits and points are the same for all types.
- **One limit index for every type.** `limitKey` is written once, when the ticket is created, and never updated. So a new type's "only one open" rule needs no schema change.
- **What `api` exposes:** the type only as its id `String`, on the `Ticket` record and on events.

---

## 2. Architecture

```
tickers/
├── buildSrc/      conventions, tickers-shared-relocation, paper-adapter (module build)
├── api/           Ticket types, Bukkit events, TicketsApi service interface
├── paper/         the host plugin
└── modules/
    ├── notifications/   player-notifications
    ├── webhooks/        Discord webhooks
    ├── placeholders/    PlaceholderAPI
    ├── chat/            CarbonChat ticket chat + transcript capture
    ├── fireworks/       packetevents visual fireworks
    └── namebook/        Namebook name and UUID lookups
```

- **Build:**
  - group `com.minecraftcitiesnetwork`, package `com.minecraftcitiesnetwork.tickers`;
  - Java 25, Paper API `26.3.build.236-stable` (Minecraft 26.3), matching your other 26.3 projects such as LPM and friends;
  - plugin-infrastructure `1.0.0-SNAPSHOT` from `https://maven.minecraftcitiesnetwork.com/snapshots`.
- **Shading:** the host shades and relocates plugin-infrastructure, Configurate, MyBatis, the MariaDB driver and Jedis under `com.minecraftcitiesnetwork.tickers.libraries`, through `tickers-shared-relocation`. Modules apply the same convention.
- **`api`:** exposes `TicketsApi` through Bukkit's `ServicesManager`. It offers read access to tickets, presence and profiles; a `TranscriptWriter`; a replaceable `NameResolver` (D16); and the event types. Modules and other plugins depend on `api` only.

### Event flow (all pieces)

```
Action on server A (command, dialog button, or sweeper)
 └─ service method on dbExec: conditional UPDATE / transaction  → won? (row count)
     └─ if won: EventBus.publish(TicketEventMessage)
          ├─ A: EventDelivery delivers locally now, fires the api Bukkit event
          └─ Redis → every other server: EventDelivery delivers to its local players,
                     fires the api Bukkit event (isLocalOrigin = false)
 Modules listen to the api Bukkit events on every server and act on the ones they own:
   notifications → recipients routed to this server (R14.7/R14.9)
   webhooks      → only events with isLocalOrigin = true (posted exactly once)
   chat          → membership changes; transcript lines from local senders
```

The event types are opened, claimed, cancelled, rejected, dropped and closed. They also cover:
- held, held reminder, resumed and requeued;
- removed and transferred;
- helper joined and helper left;
- escalated and escalation unavailable;
- suspended and unsuspended;
- duty changed;
- points earned.

---

## 3. Ticket lifecycle

```mermaid
stateDiagram-v2
    [*] --> WAITING: open (help menu or report)
    WAITING --> SUSPENDED: owner is staff and handles another ticket, or manual suspend
    SUSPENDED --> WAITING: owner no longer handling, or manual resume
    WAITING --> IN_PROGRESS: claim, take next, select
    IN_PROGRESS --> IN_PROGRESS: transfer, escalate, helpers join or leave
    IN_PROGRESS --> ON_HOLD: owner or lead away longer than the debounce
    ON_HOLD --> IN_PROGRESS: absent party back within grace
    ON_HOLD --> WAITING: grace expired, requeued in original place
    IN_PROGRESS --> FINISHED: close (resolved)
    WAITING --> FINISHED: cancel, reject
    SUSPENDED --> FINISHED: cancel
    IN_PROGRESS --> FINISHED: drop
    ON_HOLD --> FINISHED: drop
    FINISHED --> [*]
```

Staff can also `remove` a ticket from any open stage, which finishes it with outcome `REMOVED`. That's left out of the diagram, because it applies to every stage.

**Outcomes:** `RESOLVED`, `CANCELLED`, `REJECTED`, `DROPPED` and `REMOVED`.

**Queue order:** `ORDER BY openedTime, id`. A ticket's place in the queue is 1 plus the number of `WAITING` and `SUSPENDED` tickets ahead of it. Requeueing keeps `openedTime`, so the ticket goes back to its original place (R8.1).

**"Take next" (R4.2)** picks the oldest `WAITING` ticket that meets all of these:
- the owner is present on the network;
- it isn't the staff member's own ticket;
- it matches the category filter, if one was given.

---

## 4. Data model

All tables use these conventions:
- tables in PascalCase, columns in camelCase, indexes `idx_snake_case`;
- native `UUID` columns;
- times in `DATETIME`, always in UTC whatever zone a server runs in (a type handler does the conversion, so servers in different zones agree), durations as `BIGINT …Seconds`;
- one migration file per version, with `tickers_schema_version` as the version table.

Each piece adds its own migration, `V1` to `V5`. Nothing is deployed before piece 5, so they could still be merged later. The full schema, grouped by the piece that first needs each part (D2a explains the split):

**V1 (core)**

```sql
CREATE TABLE IF NOT EXISTS Ticket (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    type VARCHAR(64) NOT NULL,                    -- TicketType.id(): 'help' or 'report'
    category VARCHAR(64) NOT NULL,
    ownerUuid UUID NOT NULL,
    description TEXT NOT NULL,
    originServer VARCHAR(64) NOT NULL,
    openedTime DATETIME NOT NULL,
    limitKey VARCHAR(255) NULL,                   -- from TicketType.limitKey(); NULL = this ticket has no limit
    stage VARCHAR(24) NOT NULL,                   -- WAITING | SUSPENDED | IN_PROGRESS | ON_HOLD | FINISHED
    activeLimitKey VARCHAR(255) AS (IF(stage <> 'FINISHED', limitKey, NULL)) PERSISTENT,
    UNIQUE KEY idx_ticket_active_limit (activeLimitKey)
);
CREATE INDEX IF NOT EXISTS idx_ticket_stage_opened ON Ticket (stage, openedTime, id);
CREATE INDEX IF NOT EXISTS idx_ticket_owner_type ON Ticket (ownerUuid, type, stage);

CREATE TABLE IF NOT EXISTS TicketReport (
    ticketId BIGINT NOT NULL PRIMARY KEY,         -- details of the built-in 'report' type
    reportedUuid UUID NOT NULL,
    CONSTRAINT fk_ticket_report_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_report_reported ON TicketReport (reportedUuid);

CREATE TABLE IF NOT EXISTS TicketHandler (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    ticketId BIGINT NOT NULL,
    staffUuid UUID NOT NULL,
    role VARCHAR(16) NOT NULL,                    -- LEAD | HELPER (HELPER from piece 4)
    joinedTime DATETIME NOT NULL,
    leftTime DATETIME NULL,                       -- NULL = still working on it
    activeLeadStaff UUID AS (IF(role = 'LEAD' AND leftTime IS NULL, staffUuid, NULL)) PERSISTENT,
    activeLeadTicket BIGINT AS (IF(role = 'LEAD' AND leftTime IS NULL, ticketId, NULL)) PERSISTENT,
    activeMemberTicket BIGINT AS (IF(leftTime IS NULL, ticketId, NULL)) PERSISTENT,
    activeMemberStaff UUID AS (IF(leftTime IS NULL, staffUuid, NULL)) PERSISTENT,
    UNIQUE KEY idx_ticket_handler_active_lead_staff (activeLeadStaff),
    UNIQUE KEY idx_ticket_handler_active_lead_ticket (activeLeadTicket),
    UNIQUE KEY idx_ticket_handler_active_member (activeMemberTicket, activeMemberStaff),
    CONSTRAINT fk_ticket_handler_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_handler_ticket ON TicketHandler (ticketId, joinedTime);
CREATE INDEX IF NOT EXISTS idx_ticket_handler_staff ON TicketHandler (staffUuid, leftTime);

CREATE TABLE IF NOT EXISTS TicketResolution (
    ticketId BIGINT NOT NULL PRIMARY KEY,
    outcome VARCHAR(24) NOT NULL,                 -- RESOLVED | CANCELLED | REJECTED | DROPPED | REMOVED
    finishedTime DATETIME NOT NULL,
    finishedByUuid UUID NULL,                     -- NULL = console or the system
    rejectReason TEXT NULL,                       -- set exactly when outcome = 'REJECTED'
    CONSTRAINT fk_ticket_resolution_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id),
    CONSTRAINT chk_ticket_resolution_reason CHECK ((outcome = 'REJECTED') = (rejectReason IS NOT NULL))
);
CREATE INDEX IF NOT EXISTS idx_ticket_resolution_finished ON TicketResolution (finishedTime);

CREATE TABLE IF NOT EXISTS Cooldown (
    playerUuid UUID NOT NULL,
    kind VARCHAR(64) NOT NULL,                    -- the ticket type id
    expiresTime DATETIME NOT NULL,
    PRIMARY KEY (playerUuid, kind)
);

CREATE TABLE IF NOT EXISTS PlayerProfile (
    playerUuid UUID NOT NULL PRIMARY KEY,
    name VARCHAR(16) NOT NULL,
    nameLower VARCHAR(16) NOT NULL,
    lastServer VARCHAR(64) NOT NULL,
    lastSeenTime DATETIME NOT NULL,
    isStaff BOOLEAN NOT NULL,
    staffTier VARCHAR(64) NULL                    -- NULL = staff with no tier, or not staff
);
CREATE INDEX IF NOT EXISTS idx_player_profile_name_lower ON PlayerProfile (nameLower);
CREATE INDEX IF NOT EXISTS idx_player_profile_staff ON PlayerProfile (isStaff, lastServer);
```

**Where the old single-table columns went**

| Fact | Table |
|---|---|
| Reported player | `TicketReport`. Each type's own details go in its own table. |
| Current lead, claim time (the lead row's `joinedTime`) | `TicketHandler`: role `LEAD`, `leftTime IS NULL` |
| Helpers, previous leads | `TicketHandler`: rows with `leftTime` set |
| Finish time, outcome, who finished it, reject reason | `TicketResolution` |
| Hold party, deadline, last notice | `TicketHold` |
| Suspension mode | `TicketSuspension` |

**Limit keys of the built-in types**
- `help`: `help:<ownerUuid>` (R2.4).
- `report`: `report:<ownerUuid>:<reportedUuid>` (R11.4). A player can therefore hold one help ticket and several reports about different players at once.

**V2 (stats and shop)**

```sql
CREATE TABLE IF NOT EXISTS TicketCredit (
    ticketId BIGINT NOT NULL,
    staffUuid UUID NOT NULL,
    role VARCHAR(16) NOT NULL,                    -- LEAD | HELPER | PRIOR_LEAD | REJECTER
    kind VARCHAR(16) NOT NULL,                    -- RESOLVED | REJECTED
    creditedTime DATETIME NOT NULL,
    PRIMARY KEY (ticketId, staffUuid),
    CONSTRAINT fk_ticket_credit_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_credit_staff ON TicketCredit (staffUuid, creditedTime);

CREATE TABLE IF NOT EXISTS StatsReset (
    staffUuid UUID NOT NULL PRIMARY KEY,
    resetTime DATETIME NOT NULL,
    resetByUuid UUID NULL                         -- NULL = console
);

CREATE TABLE IF NOT EXISTS ShopBalance (
    staffUuid UUID NOT NULL PRIMARY KEY,
    points BIGINT NOT NULL,
    CONSTRAINT chk_shop_balance_points CHECK (points >= 0)
);

CREATE TABLE IF NOT EXISTS PointLedger (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    staffUuid UUID NOT NULL,
    delta BIGINT NOT NULL,
    kind VARCHAR(16) NOT NULL,                    -- EARN_RESOLVE | EARN_REJECT | PURCHASE | ADJUST
    ticketId BIGINT NULL,                         -- set for EARN_*
    rewardId VARCHAR(64) NULL,                    -- set for PURCHASE
    actorUuid UUID NULL,                          -- set for ADJUST; NULL = console
    note TEXT NULL,                               -- set for ADJUST
    createdTime DATETIME NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_point_ledger_staff ON PointLedger (staffUuid, createdTime);
```

`PointLedger` keeps one table for all four kinds, with nullable columns. That's on purpose: it's an append-only log that's always read as one list, per staff member, in time order. Splitting it by kind would turn every balance history into a four-way `UNION`.

**V3 (resilience)**

```sql
CREATE TABLE IF NOT EXISTS TicketHold (
    ticketId BIGINT NOT NULL PRIMARY KEY,         -- exists exactly while stage = 'ON_HOLD'
    party VARCHAR(8) NOT NULL,                    -- LEAD | OWNER
    startedTime DATETIME NOT NULL,
    deadline DATETIME NOT NULL,
    lastNoticeTime DATETIME NULL,                 -- NULL = no reminder sent yet
    CONSTRAINT fk_ticket_hold_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_ticket_hold_deadline ON TicketHold (deadline);

CREATE TABLE IF NOT EXISTS TicketSuspension (
    ticketId BIGINT NOT NULL PRIMARY KEY,         -- exists exactly while stage = 'SUSPENDED'
    mode VARCHAR(8) NOT NULL,                     -- AUTO | MANUAL
    startedTime DATETIME NOT NULL,
    CONSTRAINT fk_ticket_suspension_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);

CREATE TABLE IF NOT EXISTS StaffDuty (
    staffUuid UUID NOT NULL PRIMARY KEY,          -- a row means off duty
    offUntil DATETIME NOT NULL
);
```

`StaffDuty` also follows the "a row means a state" pattern. Coming back on duty deletes the row, instead of setting a nullable column.

**V4 (collaboration)**

```sql
CREATE TABLE IF NOT EXISTS Mentorship (
    mentorUuid UUID NOT NULL,
    menteeUuid UUID NOT NULL,
    createdByUuid UUID NULL,                      -- NULL = console
    createdTime DATETIME NOT NULL,
    PRIMARY KEY (mentorUuid, menteeUuid)
);

CREATE TABLE IF NOT EXISTS ReturnPoint (
    staffUuid UUID NOT NULL PRIMARY KEY,
    server VARCHAR(64) NOT NULL,
    worldName VARCHAR(64) NOT NULL,
    x DOUBLE NOT NULL, y DOUBLE NOT NULL, z DOUBLE NOT NULL,
    yaw FLOAT NOT NULL, pitch FLOAT NOT NULL,
    createdTime DATETIME NOT NULL
);
```

**V5 (ticket chat)**

```sql
CREATE TABLE IF NOT EXISTS TranscriptLine (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    ticketId BIGINT NOT NULL,
    senderUuid UUID NOT NULL,
    message TEXT NOT NULL,                        -- plain text, never MiniMessage
    sentTime DATETIME NOT NULL,
    CONSTRAINT fk_transcript_line_ticket FOREIGN KEY (ticketId) REFERENCES Ticket (id)
);
CREATE INDEX IF NOT EXISTS idx_transcript_ticket ON TranscriptLine (ticketId, id);

CREATE TABLE IF NOT EXISTS ChatReturn (
    playerUuid UUID NOT NULL PRIMARY KEY,
    previousChannel VARCHAR(128) NOT NULL
);
```

---

## 5. Behaviour by area

### 5.1 Help menu, opening and reports (piece 1)

**The help menu (R2.1, R2.12–R2.16)**
- Built from `help-menu.yml`: title, intro, columns, width, close button, categories and buttons.
- **Categories:** `id → {label, colour, description-required}`.
- **Buttons:** label, colour, tooltip, an optional permission, and a list of actions.
- **Actions:**
  - `message <MiniMessage>`: server-owner text, sent as is;
  - `player-command <command>`: run as the player;
  - `open-ticket <type> [category]`: opens that type's dialog, built from its `fields()`, with the category preset. The default menu uses `open-ticket help question`, `open-ticket help exploit` and `open-ticket report`;
  - `submit-other`: opens a `help` ticket with the "other" category, using the menu's "other" text box.
- A button naming an unknown type, for example a typo in `help-menu.yml`, is hidden. A WARNING is logged once at load.
- `/ticket` with no arguments opens the menu. There is no `create` subcommand, which keeps R2.1.

**Opening a ticket (R2.4, R2.5, R2.7, R11.5)**
1. The host resolves player fields, then calls `validate`. `Invalid` is shown to the player with the type's own message.
2. Then, in one transaction:
   1. If an open ticket already holds the type's `limitKey`, the result is `AlreadyOpen`. This comes before the cooldown, so a player who already has a ticket is told about that ticket, not told to wait (R2.4).
   2. Check the cooldown for the type's id.
   3. Insert the `Ticket` with the type's `limitKey`. A duplicate on `idx_ticket_active_limit` means `AlreadyOpen`, and the message key used is `<type>.already-open`, so each type words it its own way.
   4. Call the type's `insertDetails(...)` on the same session.
   5. Upsert the cooldown, with `expiresTime = now + cooldownSeconds()`.
   6. Commit.

The reply gives the player's place in the queue (R2.7).

**Validating what the player typed**
- Descriptions are trimmed and checked on the server against `description.max-length` (default 1000) and `max-lines` (default 8). Dialog limits are only enforced by the client, so they can't be trusted.
- Descriptions are always inserted into messages with `MessageContainer.value()`.

**Reports (R11): the built-in `report` type**
- **Fields:** a player field ("Player to report") and a required text field (the description).
- **Finding the player:** resolved through `NameResolver` (D16). Without Namebook, that means anyone who has joined since the plugin was installed. An unknown name gets "never joined", and reporting yourself is refused.
- **Storage:** its details go in `TicketReport`.
- **`describe`:** adds "Reported: <name>", with the name looked up when it's shown.
- **The reported player is never told (R11.3):** the type defines no message for them, and no event is ever addressed to the subject of a ticket.

**The built-in `help` type**
- **Fields:** the description text field. Whether it's required comes from the category's `description-required`.
- **Details:** none beyond the shared `Ticket` columns, so its store does nothing.
- **R4.17:** "the staff member's own help ticket" means their open `Ticket` with type `help`, found through `idx_ticket_owner_type`.

**Blocking when no staff are online (R2.11)**
- With `block-without-staff: true`, opening a ticket is refused unless presence shows at least one staff member who is on duty.
- If Redis is down, presence can't be checked, so the setting is skipped and tickets are allowed.

### 5.2 Queue and handling (piece 1, with piece 3 and 4 additions)

**The queue dialog (R4.1, R2.17)**
- Paginated, with `queue.page-size` entries per page (default 8).
- Filterable by category and by type.
- Each entry shows its place, opened time, owner and online dot, server, type, category in its colour, and description. Suspended entries are marked.
- Each entry opens a detail view with **Claim** and **Reject**.
- `/ticket list` prints the same information to chat or the console.

**Claiming (R4.2–R4.4, R2.6, R4.17)**

One transaction:
1. Check R4.17: the staff member has no open help ticket of their own in `IN_PROGRESS` or `ON_HOLD`.
2. `UPDATE Ticket SET stage='IN_PROGRESS' WHERE id=? AND stage='WAITING' AND ownerUuid <> ?`. Zero rows means `AlreadyClaimed` or `OwnTicket`, told apart by re-reading the row.
3. Insert the `TicketHandler` row with role `LEAD`. A duplicate on `idx_ticket_handler_active_lead_staff` means `AlreadyLeading`. The session closes without committing, so step 2 is undone.
4. If the staff member has their own `WAITING` ticket, it's set to `SUSPENDED` and a `TicketSuspension` row is inserted with mode `AUTO` (R4.15; piece 3).
5. Commit and publish the claim event.

**After a claim, on the main thread**
- Invulnerability and flight follow `StaffEffects` (R4.6, R4.11).
- Auto-teleport (R4.5):
  - if the owner is on the same server, teleport straight away;
  - otherwise, from piece 4, save a `ReturnPoint`, write the arrival record and transfer (D8);
  - before piece 4, the handler is told the owner's server instead.

**StaffEffects (R4.6, R4.11)**
- Holds, in memory on each server, which players it made invulnerable and which it gave flight.
- It clears only what it set. Flight from anywhere else is left alone.
- On join, it reapplies effects if the player is still leading or helping on an active ticket. This covers both server moves and restarts.

**Details, teleport and flight (R4.9–R4.11)**
- `info` shows the ticket's details.
- `tp` moves the handler to the owner, across servers from piece 4.
- `fly` toggles flight.
- Helpers can use all three (R10.4).

**Finishing.** Every way of finishing a ticket (cancel, reject, drop, remove, rate, dismiss) goes through `TicketTransitions.finish(ticketId, expectedStages, outcome, actor, reason)`. In one transaction it:
1. runs the conditional stage update to `FINISHED`;
2. inserts the `TicketResolution` row;
3. sets `leftTime` on every active `TicketHandler` row;
4. deletes any `TicketHold` or `TicketSuspension` row.

**Drop and close (R4.13, R4.14)**
- **Drop:** `finish` from `IN_PROGRESS` or `ON_HOLD`, with outcome `DROPPED`.
- **Close** is one transaction:
  1. read every handler row, to decide who is credited (D12);
  2. `finish` from `IN_PROGRESS`, with outcome `RESOLVED`;
  3. credits written and points earned (D14).
  - In piece 1, before credits exist, close is just the `finish`.
- **Reject** is `finish` from `WAITING` with outcome `REJECTED`. From piece 2, the same transaction also writes a credit for the staff member who rejected it and earns their points. A rejection from the console credits nobody.
- Both clear `StaffEffects` for every handler.
- Both offer the return button (R12.5; piece 4).
- Both trigger auto-resume of suspended tickets (R4.15; piece 3).

**Rejecting (R5)**
- The reject dialog lists the configured reasons (`reject-reasons` in `settings.yml`) as buttons, plus a free-text field.
- From the console: `reject <player> <reason…>`.
- The update is conditional on `WAITING`, and saves the reason and who rejected it.

**Cancelling (R3.1)** is conditional on `WAITING` (or `SUSPENDED`) and on the player being the owner.

**Status and stats (R3.2–R3.4)**
- `status` reports the owner's stage, with their place in the queue or the time left on hold.
- For staff, `status` reports the ticket they're leading or helping on.
- `stats` shows the counts waiting and being handled, and the number finished today (by `time-zone`) and all-time. For a staff member it adds their own resolved and rejected counts. `stats <name>` shows another staff member's.

**Alerts and the join notice (R2.8, R2.9, R4.7, R4.8, R8.7)**
- Delivered by `EventDelivery` on every server to local staff who are on duty, and to the local owner.
- The new-ticket sound is on by default.
- On join, staff are told how many tickets are waiting.

### 5.3 Stats and shop (piece 2)

**Who gets credit (R7.7, D12)**
- **A resolved ticket:**
  - `credit-mode: ALL_HANDLERS` (the default): every staff member with a `TicketHandler` row on the ticket. The current lead has role `LEAD`, earlier leads `PRIOR_LEAD`, and helpers `HELPER`.
  - `credit-mode: LEAD_ONLY`: only the current lead.
- **A rejected ticket:** the staff member who rejected it, with role `REJECTER`.

**Stats (R7.1, R7.2, R7.5)**
- Counted from `TicketCredit` rows whose `creditedTime` is after the staff member's `StatsReset`.
- They give tickets resolved, tickets rejected and the total.
- The leaderboard is ordered by the total, then by resolved, then by UUID.
- Names are looked up through `NameResolver`, so they aren't case-sensitive and survive name changes.

**History (R7.3)**
- A paginated dialog of finished tickets, also available in chat or the console.
- Each entry opens its details: owner, handlers, outcome, reason, times, and the transcript (R17.7).

**Resetting stats (R7.4)**
- `reset <name>` opens a confirmation dialog first. On the console it's `reset <name> confirm`.
- It then upserts `StatsReset`.

**The shop (R7.8–R7.17), from `shop.yml`**
- **`enabled`:** when off, no points are earned, there's no shop command, nothing is mentioned in messages, and no balance placeholders exist.
- **`points.resolve`:** what each credited staff member earns for a resolved ticket. Default 1.
- **`points.reject`:** what the staff member who rejected a ticket earns. Default 1.
- **Rewards:** `id → {name, tooltip, cost, permission?, commands[]}`.

**Buying a reward**
1. A confirmation dialog shows the cost and the balance afterwards (R7.13).
2. In one transaction, a conditional debit (D14) and a `PURCHASE` ledger row.
3. Back on the main thread, the reward's commands run as the console, with `<player>` and `<uuid>` filled in.
- If the debit returns 0 rows, the staff member is told how many more points they need.
- Commands run on the server where the reward was bought.

**Balances and adjustments**
- Earned points are announced to the staff member (R7.10).
- Balances, the purchase log and adjustments (R7.11, R7.14, R7.15) are commands that also work from the console.
- Each adjustment records who made it and why.

### 5.4 Resilience (piece 3)

**Going on hold (R8.1, R8.2, D6, D7).** The sweeper, every 5 seconds:
- **Lead away:** for an `IN_PROGRESS` ticket whose lead has been absent from presence for longer than the debounce, in one transaction:
  1. `UPDATE Ticket SET stage='ON_HOLD' WHERE id=? AND stage='IN_PROGRESS'`;
  2. insert `TicketHold` with party `LEAD` and `deadline = now + grace`.
- **Owner away:** the same, with party `OWNER`, when the owner is the one absent.
- **Party back:** when the absent party is present again, `ON_HOLD` goes back to `IN_PROGRESS`, the `TicketHold` row is deleted, and the ticket is resumed.
- **Deadline passed:** the ticket is requeued, in one transaction:
  1. `ON_HOLD` back to `WAITING`, with `openedTime` unchanged, so it returns to its original place;
  2. the `TicketHold` row deleted;
  3. `leftTime` set on every active handler row, which releases the lead.
  - The handler's `StaffEffects` are cleared through the event.
- **Keeping everyone informed:** every `hold.notice-seconds` (default 60), the other party is told how long is left, updating `TicketHold.lastNoticeTime`.
- **Settings:** `hold.grace-seconds` (default 600) and `away-debounce-seconds` (default 15).

**Restarts (R8.5)**
- There is nothing extra to do. State is in the database, and the sweeper handles tickets whose lead never came back.
- Cooldowns, reminders and suspensions are all rows in the database.

**Other players' tickets (R8.4, R8.6)**
- Waiting tickets are never touched when their owner logs out.
- `remove <player>` sets every open ticket of that player to `FINISHED`, `REMOVED`. It works offline and from the console, using `PlayerProfile`.

**Duty (R9)**
- **Going off duty:** `duty off <duration>`. The duration is required, and is parsed by plugin-infrastructure's duration parser. It inserts or updates the `StaffDuty` row.
  - It's refused while the staff member leads a ticket (R9.3).
- **Coming back:** `duty on` returns early by deleting the row. The sweeper deletes rows whose `offUntil` has passed, with a conditional `DELETE … WHERE offUntil <= now`, and the server whose delete won announces it.
- **Visibility:** duty is published in presence and with the duty-changed event.
- **Effect:** the alert filter, "staff online", transfer and escalation lists all skip staff who are off duty (R9.2).
- **Listing:** `duty list` shows who is off duty and until when (R9.4).

**Suspension (R4.15–R4.17)**
- **Automatic:** suspended on claim, as in 5.2.
- **Automatic resume:** after any event that ends someone's handling (close, drop, transfer away, requeue, helper leaving), the sweeper resumes their `SUSPENDED/AUTO` tickets if they no longer lead or help on anything. It does this through a conditional update and announces it.
- **By hand:** `suspend` and `resume` set and clear `MANUAL`. Manual suspensions are never resumed automatically.

### 5.5 Collaboration (piece 4)

**Moving across servers (R4.5, R4.9, R12.2, R12.5)**
- Uses transfer packets, as in D8. A `ReturnPoint` is saved before the first move of each ticket.
- When the staff member's handling ends, they get a clickable **Return** line that runs `/ticket return`. That command transfers them or teleports them back, then deletes the point.

**Transfer (R4.12)**
- A conditional lead swap. The target must be:
  - present and on duty;
  - not leading another ticket (the unique index enforces this);
  - not the owner.
- The old lead's handler row gets `leftTime`, and the new lead gets a row.
- The target also must not have their own help ticket being handled (R4.17).
- Each failure is its own result case, with its own message: `TargetOffline`, `TargetOffDuty`, `TargetBusy`, `TargetIsOwner`, `TargetOwnTicketHandled` and `NotStaff`.
- **The same checks apply to joining and escalation.** Joining (R10.3) and escalation targets (R13.2) are checked against the owner (R2.6) and against the R4.17 rule. So nobody can join, or be handed, their own ticket, or take on more work while their own ticket is being handled.

**Helpers and mentors (R10)**
- **Managing mentorships:** `mentor add <mentor> <mentee>`, `mentor remove …` and `mentor list`, plus a dialog. Needs `tickers.command.mentor.manage`.
- **Joining:** `join <player>` adds a `HELPER` row when either:
  - the sender is a mentor of the ticket's lead; or
  - the sender has `tickers.command.join.any`.

  The owner and the lead are told (R10.3).
- **Leaving:** `leave` ends helping.
- Only the lead may close, drop, transfer or escalate (R10.4).

**Escalation (R13)**
- **Tiers:** `tiers.yml` lists them in order, each with an id, a name and a permission. A staff member's tier is the highest one whose permission they hold. It's recorded in presence and `PlayerProfile`.
- **Escalating:**
  1. The escalate dialog lists staff of the next tier up who are present, on duty and not leading.
  2. Choosing one runs a handover: a transfer, with an escalated event.
- **No one available:** the handler is told, and an escalation-unavailable event is published. The `notifications` module sends it to staff of that tier who are offline.

### 5.6 Integrations (piece 5): feature modules

Every module has its own `module-manifest.yml` with `expected-plugin-class: com.minecraftcitiesnetwork.tickers.TickersPlugin`. Modules whose plugin is missing log one INFO line and do nothing.

**`notifications` (player-notifications 1.5 or later; `reloadable: true`)**
- **Categories (R14.1, R14.2):** registers them on start and unregisters them on shutdown:
  - new tickets;
  - claimed or transferred;
  - on-hold updates;
  - closed;
  - dropped or rejected;
  - escalations.
- **Default channels (R14.5):** player-notifications reads default channels per notification type only from its own `delivery-defaults.yml`, which the server owner owns, and it has no API for a plugin to set them.
  - So on every start, the module writes a ready-to-copy snippet to `modules/notifications/defaults/delivery-defaults.yml`, overwriting it each time. It suggests `discord-dm` for new tickets (the live alert is already in chat), `chat` and `discord-dm` for escalations, and `chat` for everything else.
  - The module's README section in `CLAUDE.md` tells server owners to merge the snippet into player-notifications' file.
  - Until they do, player-notifications' global `default-media` applies.
  - *Why not write player-notifications' file ourselves:* that file belongs to the server owner, and player-notifications never rewrites it either.
- **Routing (R14.7, R14.9):** this server sends to:
  - recipients who are present on this server; and
  - recipients who are offline and whose `PlayerProfile.lastServer` is this server.

  Offline staff lists come from `PlayerProfile.isStaff` and `staffTier`. Each recipient is therefore notified by exactly one server.
- **No double messages:** an owner or handler who is online already has the live message, so nothing is pushed to them. How a ticket ended (closed, dropped, rejected, removed) is stored in their inbox as read.
- **Sending:** uses `enqueueAndDeliver` with an explicit player list, so delivery is immediate (R2.10). Mutes and silences always apply, and there's no bypass (R14.6).
- **Discord DMs (R14.10):** for new tickets, they reach staff who are in game too, if that's their preference.
- **Stale alerts (R14.8):**
  - New-ticket alerts use the key `tickers:new:<ticketId>` and expire after 1 hour.
  - On the claim, reject, cancel or remove event, every server calls `clearNotification` for that key on its own player-notifications.
  - Closed, dropped and rejected notifications are kept.

**`webhooks` (`reloadable: true`)**
- **Configuration (R14.3):** `webhooks.yml` maps event types to webhook URLs and message templates. Templates are Discord JSON with `<placeholders>`, and values are JSON-escaped.
- **Exactly once:** only events with `isLocalOrigin` are posted.
- **Sending:** JDK `HttpClient` on its own single-thread executor.
- **Rate limits and retries:**
  - an HTTP 429 response is retried after its `retry_after`;
  - any other failure is logged as a WARNING and dropped after 3 tries.
- **Replaces commands (R14.4):** server commands are not run on ticket events.

**`placeholders` (PlaceholderAPI; `reloadable: false`)**
- Registers the `tickers` expansion: waiting and in-progress counts; finished today; a staff member's resolved, rejected and total counts; leaderboard name and value by rank; and shop balance (R7.6, R7.17).
- PlaceholderAPI calls happen on the main thread, so values come from a cache refreshed asynchronously every `refresh-seconds` (default 30). A placeholder never queries the database.

**`chat` (CarbonChat 3; `reloadable: true`)**
- **One channel (R17.1, R17.2):** registers a single `ChatChannel`, `tickers:ticket`, with `shouldCrossServer() = true`. Its `recipients(sender)` returns the members of the sender's active ticket: the owner, the lead and helpers.
- **Membership:** each server builds the member list from an in-memory map kept in step with ticket events, and seeded from the database on start. Every server answers from the same database, so all servers agree.
- **No parties (R17.2):** parties are never used, so players stay in their own.
- **Joining and leaving chat (R17.3–R17.5):**
  - when someone becomes a member, their current channel is saved in `ChatReturn` and they're switched into ticket chat;
  - when they stop being a member, they're switched back and the row is deleted;
  - the channel's quick prefix and command allow one-off messages and switching back and forth;
  - members are told when someone joins or leaves the chat.
- **Recording notice (R17.8):** when ticket chat starts, the owner is told it's saved and staff can read it.
- **Transcripts (R17.6):**
  - a MONITOR-priority listener on `CarbonChatEvent` for this channel, where the event isn't cancelled and the sender is local;
  - it takes the message as plain text and writes it through `TicketsApi.transcriptWriter()` into `TranscriptLine`;
  - each message is only captured on the sender's server, so it's saved exactly once.
- **Viewing transcripts (R17.7):** a host feature, through `transcript <ticketId>` (dialog or console) and from history.

**`fireworks` (packetevents; `reloadable: true`)**
- **Trigger (R6.5):** the closed event, for each credited handler who is online on this server. The event carries the credited staff.
- **Visual only (R6.6):** sends packets to spawn a firework rocket entity to players nearby, then the "explode" entity status, then the destroy packet. Nothing exists on the server, so there's no damage and no knockback.
- **Configuration:** colours, fade colours, shape, trail, flicker and flight time come from the module's `config.yml`.

**`namebook` (Namebook; `reloadable: false`)**
- **On start:** finds the `Namebook` service through `NamebookFinder.find(server.getServicesManager())`. If it's found, the module registers a `NameResolver` that asks Namebook first and falls back to the host's resolver (D16).
- **On shutdown:** puts the host's resolver back.
- **Binding:** every Namebook type stays in the binding class, so the module loads without Namebook (`modules` skill).
- **Errors:** if a Namebook call fails, or returns empty, the host's resolver is used for that lookup. The failure is logged at FINE, since Namebook already treats its own outages as "unknown".
- **Effect on reports (R11.1):** with Namebook, a report can name any player Namebook resolves, including Bedrock players and players who joined before this plugin was installed. Reporting yourself is still refused.

---

## 6. Commands and permissions

There's one Brigadier root, `ticket`, with the alias `tickets` (R15.1). No command uses flags, so Cloud isn't needed.

| Subcommand | Permission (`tickers.command.…`) | Console | Piece |
|---|---|---|---|
| *(none)* → help menu, `report` | `open`, `report` | no | 1 |
| `cancel`, `status`, `stats` | `cancel`, `status`, `stats` | stats only | 1 |
| `list [page] [category]`, `next [category]`, `select <player>` | `list`, `next`, `select` | list | 1 |
| `info`, `tp`, `fly`, `drop`, `close` | same names | no | 1 |
| `reject <player> [reason…]` | `reject` | yes (reason required) | 1 |
| `help`, `about`, `reload` | `help` (true), `about` (true), `reload` | yes | 1 |
| `stats <name>`, `top [count]`, `history [page]`, `reset <name> [confirm]` | `stats.others`, `top`, `history`, `reset` | yes | 2 |
| `shop`, `points [name]`, `points log [name]`, `points add/remove <name> <n> <reason…>` | `shop`, `points`, `points.others`, `points.log`, `points.adjust` | all but `shop` | 2 |
| `remove <player>` | `remove` | yes | 3 |
| `duty off <duration>`, `duty on`, `duty list`, `duty off <player> <duration>` | `duty`, `duty.list`, `duty.others` | list, others | 3 |
| `suspend`, `resume` | `suspend` | no | 3 |
| `return`, `transfer <staff>`, `join <player>`, `leave`, `escalate` | `return`, `transfer`, `join` / `join.any`, `join`, `escalate` | no | 4 |
| `mentor add/remove/list …` | `mentor.manage` | yes | 4 |
| `transcript <ticketId>` | `transcript` | yes | 5 |

**Other permissions**
- **Defaults:** player actions are `true` and staff actions are `op`.
- **`tickers.staff`:** marks someone as staff (D4).
- **Groups (R15.7):** `tickers.player.*` and `tickers.staff.*`.
- **Help-menu buttons and shop rewards:** each can have its own `permission:`.

Every permission is declared in `paper-plugin.yml`.

---

## 7. Settings and messages

| File | Record or reader | Reloadable | Contents |
|---|---|---|---|
| `network.yml` | `NetworkSettings` | no | `server-id`, `redis-url`, Redis credentials, `servers: {id: {host, port}}` |
| `database.yml` | `DatabaseSettings` | no | `url` (no `jdbc:`), username, password |
| `settings.yml` | `TicketSettings` | yes | Cooldowns for the `help` and `report` types (`types.<id>.cooldown-seconds`), description limits, auto-teleport, invulnerability, sound, block-without-staff, join notice, time zone, reject reasons, queue page size, reminder interval, credit mode, hold grace, debounce, notice interval |
| `help-menu.yml` | hand-read (D11) | yes | Menu layout, categories, buttons and actions (R2.12–R2.16, R16.8 defaults from the mockup) |
| `shop.yml` | hand-read | yes | Enabled switch, point amounts, rewards |
| `tiers.yml` | hand-read | yes | Ordered staff tiers |
| `messages.yml` | `MessageContainer` | yes | Every message (R16.1), MiniMessage only (R16.2) |
| `modules/<name>/config.yml` | per module | per module | Module settings |

**How the files are handled (`configuration` skill)**
- Default files are copied in only when they're missing, and the server owner's files are never written to (R16.4).
- `defaults/<name>.yml` reference copies are rewritten on every start.
- A WARNING lists any missing keys.
- Reload loads everything first, then swaps.

**Theme (R16.5–R16.7)**
- The `messages.yml` prefix is `<light_purple><b>SUPPORT</b></light_purple> <dark_gray>»</dark_gray>`, with a white body.
- The file header documents the colours:
  - light purple, bold: titles;
  - white, bold: headings;
  - gray: body text;
  - `#ffd166`: the main action;
  - yellow: commands;
  - red: close.
- Category colours come from `help-menu.yml`.

**No usage statistics (R16.3).**

---

## 8. Conventions applied

- **configuration:** records with `@Setting` and `@Required`, `AtomicReference`s, reference copies, gap warnings, and load-then-swap reload.
- **database:**
  - MyBatis annotation mappers in neutral and `Maria…` pairs, with text-block SQL;
  - `PooledDataSource` with ping enabled, and `UUIDAsBin16Handler`;
  - a `TickersSchemaMigrator` with an explicit step list;
  - explicit transactions and sealed results.
- **localisation:** `MessageKeys`, `MessageKeysTest`, `value()` for anything a player typed (descriptions, reasons, chat lines), and a separate key for each case.
- **commands:** a Brigadier `TicketCommand.create(...)` with rules in plain classes and exhaustive switches.
- **threading:**
  - `ExecutorState(mainThreadExec, dbExec, redisExec, httpExec)`:
    - `dbExec`: a fixed pool of 4;
    - `redisExec`: a single thread for the subscription and reconnects;
    - `httpExec`: owned by the `webhooks` module.
  - The sweeper's database work runs on `dbExec`, and its Bukkit effects hop to the main thread.
  - `onDisable` shuts every pool down.
- **modules:**
  - the host owns a `ModuleLifecycleManager`, started last in `onEnable` and stopped first in `onDisable`;
  - one shared relocation convention;
  - optional plugins are declared in `paper-plugin.yml` with `required: false` and `join-classpath: true`;
  - binding classes are guarded with `LinkageError`.
- **No `null` from public methods.** A public method whose result can be absent returns `Optional<T>`, never a nullable `T`. This covers:
  - service methods;
  - `api` types, including record accessors: for example, `TicketsApi.ticket(long)` returns `Optional<Ticket>`, and `TicketTypeStore.load` returns `Optional<D>`;
  - `NameResolver` (D16);
  - mapper single-row selects, for example `Optional<TicketEntity> selectById(...)`, which MyBatis supports.

  One exception: the MyBatis entity records (`…Entity`) keep `@Nullable` components for nullable columns, because MyBatis maps a constructor argument straight from the column. They are package-private to `storage`, and are converted to domain records with `Optional` accessors at the repository boundary, so no `null` leaves the storage package. Parameters may still be `@Nullable` where absence is meaningful. This is a project rule on top of the playbook's `code-style`.
- **testing:** see section 10.

---

## 9. Error handling

- **Business outcomes** are sealed-result cases with one message each.
- **Duplicate keys** are turned into result cases at the mapper boundary.
- **Stale dialog buttons:** buttons act on a ticket id. A conditional update that matches nothing gets "this ticket has changed", along with its current stage.
- **Infrastructure failures** are logged at SEVERE through the plugin `Logger`, and the player gets `common.error`. Every future chain ends in `exceptionally`.
- **Redis down:** one WARNING per outage; local delivery only; presence-based jobs pause; the subscriber reconnects with backoff of 1, 2, 4… seconds, up to 30.
- **Startup:** these log at SEVERE and disable the plugin:
  - a migration failure;
  - a missing `server-id`;
  - a `server-id` that isn't listed in `servers`;
  - an unreachable database.

  An unreachable Redis does not.
- **Transfer failure:** if `Player#transfer` fails, or the player doesn't arrive within the arrival time-to-live, the move is abandoned. The ticket stays claimed and the handler is told.
- **Shop:** if a reward command fails after the debit, nothing is refunded automatically. The ledger row lets an admin refund it with `points add`. This is a known limitation, because command success can't be detected.
- **Modules:** a missing plugin logs INFO and the module does nothing. A broken module config raises `ModuleInitializationException`, which skips the module while the host keeps running.

---

## 10. Testing strategy

**Unit tests** (no server):
- `TicketRules` and `QueueOrdering`;
- `HelpMenuBuilder` and the other dialog model builders;
- the services, with fake mappers, `LocalEventBus`, fake `Presence`, a fixed `Clock` and `Runnable::run` executors;
- `EventDelivery`, with recording audiences and a permission predicate;
- `StaffEffects`, through a small player-state seam;
- sweeper decisions: on hold, off hold, deadline, duty expiry and auto-resume;
- credit-mode selection;
- shop affordability;
- webhook template rendering and escaping;
- notification routing (which server sends to whom).

**Database integration** (Testcontainers `mariadb:11.7`):
- every mapper and every migration;
- the unique invariants on `Ticket` and `TicketHandler`;
- `help` and `report` limit keys together: one open help ticket plus several reports about different players at once, and refusal of a second report about the same player (D17);
- after every `TicketTransitions` method, the stage and its stage table agree, and active handler rows exist only in `IN_PROGRESS` and `ON_HOLD` (D2a);
- two concurrent claims, of which exactly one wins;
- the cooldown transaction;
- requeue keeping the original place;
- conditional debit under concurrent purchases, which never goes negative;
- stats after a reset;
- transcript ordering.

**Redis integration** (Testcontainers `redis:7.4`):
- a publish reaches a second subscriber;
- a server's own echo is ignored;
- presence expiry;
- arrival records.

**Guard tests:**
- every bundled config file parses;
- `MessageKeysTest` in both directions;
- each module's manifest keys and `expected-plugin-class`.

**Live server, verified by hand.** Reported as manually verified, not covered by tests:
- every dialog's look and behaviour;
- Brigadier registration;
- invulnerability and flight;
- transfer packets between two servers, then arrival and teleport;
- the CarbonChat channel across servers. This is the "Checks to run early" item in `REQUIREMENTS.md`, and is to be done at the start of piece 5;
- packet fireworks;
- player-notifications delivery, including Discord DMs;
- PlaceholderAPI values;
- Namebook resolving a Bedrock name and a player who joined before this plugin was installed.

---

## 11. Importing old data (outside this repository)

The importer is a standalone tool in `importer/`, which git ignores (`.gitignore`).
- It reads the old plugin's ratings table. Each old record becomes one resolved ticket, and its up or down vote is discarded.
- For each old record, it writes:
  - one `FINISHED` `Ticket`;
  - its `TicketResolution` (outcome `RESOLVED`);
  - a closed `TicketHandler` lead row;
  - one `TicketCredit` row with role `LEAD`.
- It maps names to UUIDs through `PlayerProfile` first, then through the Mojang profile API for names never seen. It writes a `PlayerProfile` row for each player it resolves, so imported history can show names. Names that can't be resolved are skipped and logged.
- It writes no shop points.

It is written after piece 2, once `TicketCredit` exists, and is never committed.

---

## 12. Known limitations

- **Presence lag:** presence can be up to 60 seconds out of date after a server crash. The sweeper may see someone as present (or away) for up to 75 seconds, including the debounce.
- **Clock differences:** grace periods and cooldowns use each server's own clock. Time zones don't matter, because every time is stored in UTC, but the clocks themselves must agree. Servers are assumed to keep their time in sync with NTP; a difference of a few seconds shifts deadlines by that much.
- **Staff status lags:** a staff member demoted while offline is treated as staff for offline notifications until they next join (D5).
- **One stored notification per recipient:** stored notifications land on the recipient's last server only. Someone who rejoins elsewhere won't see them in that server's inbox (R14.7). Discord DMs still arrive.
- **No refunds for failed rewards:** shop reward commands that fail aren't refunded automatically (section 9).
- **Transfer packets need configuration:** they need `accepts-transfers: true` on every server and direct client access to each server's `host` and `port`. Servers behind a single shared address can't be reached this way.
- **MariaDB only (D9).**
- **No name history.** Only current names are known (D16). If a player renames, every screen, including old transcripts and reports, shows their new name, and nothing records what they were called at the time. If moderation ever needs past names, the fix is a single name-history table, not names copied onto tickets.
- **Types can't change the lifecycle:** they can't add stages or change how claiming works (D17). A future type that genuinely needs a different workflow would mean changing this design.
- **Reports can name accounts that never joined (with Namebook):** when Namebook falls back to playerdb.co or Mojang, a report can name a real account that has never joined the network. This was accepted because rejecting a report costs staff one click, while refusing a real player because Namebook's source wasn't the network's own database would make a correct report impossible.
- **Experimental dialog API:** if Paper changes it, only `DialogRenderer` needs updating (D10).
- **No updates until piece 5:** pieces 1–4 have no offline or Discord notifications, no webhooks and no ticket chat. Nothing is deployed until piece 5 is done.
- **Behaviour before later pieces arrive:**
  - In piece 1, close finishes the ticket straight away.
  - Before piece 3, a ticket whose handler disconnects stays in progress until they return.
  - Before piece 4, there's no teleport across servers.
