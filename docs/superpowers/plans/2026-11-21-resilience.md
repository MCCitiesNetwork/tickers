# Tickets — Piece 3 (Resilience) Implementation Plan

**Goal:** tickets survive disconnects and restarts, and staff can go off duty.
- Grace periods put tickets on hold, and return them to the queue in their original place.
- Staff can remove a player's tickets.
- Duty has a required duration.
- A staff member's own ticket is suspended automatically while they handle someone else's.

**Spec:** D6, D7, §4 V3, §5.4, §5.2 (suspension in claim), §6 piece 3 rows.
**Builds on:** pieces 1 and 2. The piece 1 conventions apply.

**Events this piece adds** to `TicketEventType`, with matching `api` events:
- `HELD` (`TicketHeldEvent`, with `party()` and `deadline()`);
- `HELD_REMINDER`;
- `RESUMED`;
- `REQUEUED` (`TicketRequeuedEvent`, with `position()`);
- `SUSPENDED` and `UNSUSPENDED`;
- `REMOVED`;
- `DUTY_CHANGED` (`StaffDutyChangedEvent`, with `staff()` and `offUntil()` as `Optional<Instant>`).

---

## Task 1: The V3 schema and its mappers

**Files**
- create `V3__resilience.sql` (spec §4 V3, verbatim).
- modify `TickersSchemaMigrator.MIGRATIONS` to add step 3.
- create `TicketHoldMapper`, `TicketSuspensionMapper` and `StaffDutyMapper`, each as a neutral plus `Maria…` pair with its entity, wired into the session and database.
- modify `AbstractDatabaseTest`'s truncate list.
- test: `ResilienceMappersTest`.

**Interfaces**

```java
public interface TicketHoldMapper {
    void insert(@NotNull TicketHoldEntity hold);
    int delete(long ticketId);
    @NotNull List<TicketHoldEntity> selectAll();
    int touchNotice(long ticketId, @NotNull Instant when);
}
public interface TicketSuspensionMapper {
    void insert(@NotNull TicketSuspensionEntity suspension);
    int delete(long ticketId);
    @NotNull Optional<TicketSuspensionEntity> selectByTicket(long ticketId);
    /** AUTO suspensions whose owner leads nothing and helps on nothing (joined against TicketHandler). */
    @NotNull List<TicketSuspensionEntity> selectAutoResumable();
}
public interface StaffDutyMapper {
    void upsert(@NotNull UUID staffUuid, @NotNull Instant offUntil);
    int delete(@NotNull UUID staffUuid);
    @NotNull List<StaffDutyEntity> selectAll();
    /** Conditional delete for the sweeper: rows whose offUntil has passed. @return the staff whose rows this call deleted */
    @NotNull List<UUID> selectExpired(@NotNull Instant now);
    int deleteIfExpired(@NotNull UUID staffUuid, @NotNull Instant now);
}
```

**Steps**

- [ ] Write the failing tests:
  - `aHoldRowIsUniquePerTicket`;
  - `autoResumableSkipsOwnersWhoStillHelpOnATicket`;
  - `deleteIfExpiredDeletesOnlyOnceAcrossTwoCalls`: two calls, and only the first returns 1.
- [ ] Run `./gradlew :paper:test --tests "*ResilienceMappersTest"` and expect FAIL: the tables and mappers don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(storage): add hold, suspension and duty tables`.

---

## Task 2: Settings

**Files**
- modify:
  - `TicketSettings`, adding `@Setting("hold") @Required @NotNull HoldSettings hold` and `@Setting("away-debounce-seconds") long awayDebounceSeconds` (0 means 15);
  - `settings.yml`, adding `hold: {grace-seconds: 600, notice-seconds: 60}` and `away-debounce-seconds: 15`.
- create `config/HoldSettings.java`.
- test: extend `BundledConfigTest`.

**Steps**

- [ ] Write the failing test: `BundledConfigTest` asserts 600, 60 and 15.
- [ ] Run `./gradlew :paper:test --tests "*BundledConfigTest"` and expect FAIL: the settings don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(config): add hold and debounce settings`.

---

## Task 3: Transitions for hold, resume, requeue, suspension and removal

**Files**
- modify `TicketTransitions`:
  - add `hold`, `resumeFromHold`, `requeue`, `suspendOwn`, `unsuspend` and `remove`;
  - extend `claim` with the automatic suspension (spec §5.2 step 4);
  - make `finish` delete `TicketHold` and `TicketSuspension` rows.
- test: `TicketTransitionsHoldTest`, `TicketTransitionsSuspensionTest`, `TicketTransitionsRemoveTest`.

**Interfaces**

```java
public enum HoldParty { LEAD, OWNER }
public @NotNull Optional<Ticket> hold(long ticketId, @NotNull HoldParty party, @NotNull Instant deadline);   // IN_PROGRESS → ON_HOLD + TicketHold; empty if lost
public @NotNull Optional<Ticket> resumeFromHold(long ticketId);                                            // ON_HOLD → IN_PROGRESS − TicketHold
public @NotNull Optional<RequeueResult> requeue(long ticketId);                                            // ON_HOLD → WAITING − TicketHold, closeAll handlers
public record RequeueResult(@NotNull Ticket ticket, int position, @NotNull List<UUID> releasedHandlers) {}
public sealed interface SuspendResult { record Suspended(@NotNull Ticket ticket) implements SuspendResult {}
    record NothingToSuspend() implements SuspendResult {} }
public @NotNull SuspendResult suspendOwn(@NotNull UUID owner, @NotNull String mode);                         // WAITING → SUSPENDED + TicketSuspension(mode)
public @NotNull Optional<Ticket> unsuspend(long ticketId, @NotNull Optional<String> onlyMode);              // SUSPENDED → WAITING − TicketSuspension
public @NotNull List<Ticket> remove(@NotNull UUID player, @Nullable UUID by);                              // finish every open ticket of the player, REMOVED
```

**Steps**

- [ ] Write the failing tests:
  - **Hold:**
    - `requeueReturnsTheTicketToItsOriginalPlace`: three waiting tickets; claim the first, hold it, requeue it. Its position is 1.
    - `requeueReleasesTheLeadSoTheyCanClaimAgain`.
    - `aLostHoldReturnsEmpty`: the ticket isn't `IN_PROGRESS`.
  - **Suspension:**
    - `claimingSomeoneElsesTicketSuspendsTheClaimantsOwnWaitingTicket`: the stage is `SUSPENDED` with mode `AUTO`, and `next` skips it.
    - `aManualSuspensionIsNotAutoResumed`.
    - `cancellingASuspendedTicketFinishesItAndDeletesTheSuspensionRow`.
  - **Removal:** `removeFinishesEveryOpenTicketOfThePlayerIncludingReports`.
  - **Stage agreement:** every test ends with `StageAgreement.assertConsistent`.
- [ ] Run `./gradlew :paper:test --tests "*TicketTransitions*"` and expect FAIL: the new transitions don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(ticket): add hold, requeue, suspension and removal transitions`.

---

## Task 4: Away tracking across the network

**Files**
- create `network/AwayTracker.java` (Redis).
- test: `AwayTrackerTest` (Testcontainers Redis).

**Interfaces**

```java
public final class AwayTracker {
    public AwayTracker(@NotNull RedisConnection redis)
    /** First server to see the player absent records when (SET NX, EX 1 day); every later caller gets that same instant. */
    public @NotNull Instant awaySince(@NotNull UUID player, @NotNull Instant now);
    public void clear(@NotNull UUID player);                    // called when presence shows them again
}
```

- *Why Redis:* the debounce (D7) must agree across servers. If each server kept its own "first seen absent" time, two servers could put the same ticket on hold at different moments.

**Steps**

- [ ] Write the failing tests:
  - `twoServersAgreeOnWhenAPlayerWentAway`: two trackers on one Redis. The second call, with a later `now`, returns the first instant.
  - `clearingStartsTheClockAgain`.
- [ ] Run `./gradlew :paper:test --tests "*AwayTrackerTest"` and expect FAIL: `AwayTracker` doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(network): track when players went away, network-wide`.

---

## Task 5: The network sweeper

**Files**
- create:
  - `sweep/SweepPlanner.java`, which is pure;
  - `sweep/SweepAction.java`, a sealed interface;
  - `sweep/NetworkSweeper.java`, which applies the actions.
- modify `TickersPlugin`: schedule the sweeper every 100 ticks. Its work runs on `dbExec`.
- test: `SweepPlannerTest`, `NetworkSweeperTest` (database and Redis).

**Interfaces**

```java
public sealed interface SweepAction {
    record Hold(long ticketId, @NotNull HoldParty party, @NotNull Instant deadline) implements SweepAction {}
    record Resume(long ticketId) implements SweepAction {}
    record Requeue(long ticketId) implements SweepAction {}
    record HoldNotice(long ticketId) implements SweepAction {}
    record EndDuty(@NotNull UUID staff) implements SweepAction {}
    record Unsuspend(long ticketId) implements SweepAction {}
}
public final class SweepPlanner {
    /** Pure: given the tickets, holds, presence, away-since times, duty rows, auto-resumable suspensions and now, lists what to do. */
    public static @NotNull List<SweepAction> plan(@NotNull SweepInput input, @NotNull TicketSettings settings);
}
public record SweepInput(@NotNull List<Ticket> inProgress, @NotNull List<HoldRow> holds, @NotNull Map<UUID, PresenceEntry> present,
                         @NotNull Map<UUID, Instant> awaySince, @NotNull List<UUID> dutyExpired, @NotNull List<Long> autoResumable,
                         @NotNull Instant now) {}
public final class NetworkSweeper implements Runnable {
    // run(): if !presence.healthy() → return (D6). Gather input (DB + Presence + AwayTracker), plan, apply each action through
    // TicketTransitions / StaffDutyMapper; publish the matching event only for actions whose update won.
}
```

**Planning rules (spec §5.4):**
- **Hold:** an `IN_PROGRESS` ticket whose lead is absent with `awaySince` older than the debounce becomes `Hold(LEAD)`. If the lead is present but the owner isn't, it becomes `Hold(OWNER)`.
- **Back or out of time:** an `ON_HOLD` ticket whose absent party is present again becomes `Resume`. If its `deadline` has passed, it becomes `Requeue`. Otherwise, it gets a `HoldNotice` once `notice-seconds` has passed since the last one.
- **Duty and suspension:** expired duty rows become `EndDuty`, and auto-resumable suspensions become `Unsuspend`.

**Steps**

- [ ] Write the failing tests:

```java
class SweepPlannerTest {

    @Test
    void aLeadAwayForLessThanTheDebounceIsNotPutOnHold() {
        Ticket ticket = TestTickets.inProgress(UUID.randomUUID(), UUID.randomUUID());
        Instant now = Instant.parse("2026-11-21T12:00:10Z");
        SweepInput input = TestSweeps.input(List.of(ticket), Map.of(ticket.owner(), TestSweeps.present("lobby")),
                Map.of(ticket.lead().orElseThrow(), Instant.parse("2026-11-21T12:00:00Z")), now);

        Assertions.assertEquals(List.of(), SweepPlanner.plan(input, TestSettings.defaults()));
    }

    @Test
    void aLeadAwayPastTheDebounceIsHeldWithTheGraceDeadline() { … }   // away since 11:59:40 → Hold(LEAD, now + 600 s)

    @Test
    void anOwnerBackBeforeTheDeadlineResumesTheTicket() { … }

    @Test
    void aPassedDeadlineRequeues() { … }

    @Test
    void aServerSwitchShorterThanTheDebounceNeverHolds() { … }        // away 5 s then present again → nothing
}
```

  - `NetworkSweeperTest.twoSweepersRunningTogetherHoldATicketOnceAndPublishOneEvent`: two sweepers on one database and Redis, run at the same time. The `RecordingBus` holds exactly one `HELD`.
  - `NetworkSweeperTest.anUnhealthyPresencePausesTheSweep`.
- [ ] Run `./gradlew :paper:test --tests "*Sweep*"` and expect FAIL: the classes don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(sweep): add the network sweeper for holds, requeues, duty and suspensions`.

---

## Task 6: Duty

**Files**
- create `duty/DutyService.java` and `duty/DutyCache.java`. The cache holds each server's copy of the duty rows: loaded on start, and updated by `DUTY_CHANGED` events.
- modify:
  - `PresenceHeartbeat` and `ProfileListener`: `onDuty` in presence comes from `DutyCache`;
  - `EventDelivery`: staff alerts skip staff who are off duty (R9.2);
  - `RedisPresence.anyStaffOnDuty()`: already reads `onDuty`.
- test: `DutyServiceTest` (database), `EventDeliveryTest`.

**Interfaces**

```java
public sealed interface DutyResult { record OffDuty(@NotNull Instant until) implements DutyResult {}
    record OnDuty() implements DutyResult {} record StillLeading() implements DutyResult {}
    record InvalidDuration(@NotNull String input) implements DutyResult {} }
public final class DutyService {
    public @NotNull CompletableFuture<DutyResult> goOff(@NotNull UUID staff, @NotNull String durationInput);  // DurationParserUtil.parse; refuses while leading (R9.3)
    public @NotNull CompletableFuture<DutyResult> goOn(@NotNull UUID staff);
    public @NotNull CompletableFuture<List<StaffDutyEntry>> list();                                         // public record StaffDutyEntry(UUID staff, Instant until)
    public boolean isOnDuty(@NotNull UUID staff);                                                          // DutyCache, main-thread safe
}
```

**Steps**

- [ ] Write the failing tests:
  - `goingOffDutyWhileLeadingIsRefused`;
  - `goingOffDutyNeedsAValidDuration`: `"soon"` gives `InvalidDuration`;
  - `offDutyStaffGetNoNewTicketAlert`.
- [ ] Run `./gradlew :paper:test --tests "*DutyServiceTest" --tests "*EventDeliveryTest"` and expect FAIL: duty doesn't exist yet.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(duty): add on and off duty with a required duration`.

---

## Task 7: Commands, status and messages for piece 3

**Files**
- modify:
  - `TicketCommand`, adding `remove <player>`, `duty off <duration>`, `duty on`, `duty list`, `duty off <player> <duration>`, `suspend` and `resume`;
  - `Permissions` and `paper-plugin.yml`;
  - `TicketService.status`: `OnHold(ticket, party, deadline)` and `Suspended(ticket)` cases;
  - `TicketReplies`;
  - `messages.yml` and `MessageKeys`:
    - `status.on-hold-lead` and `status.on-hold-owner`, with `<minutes>`;
    - `status.suspended`;
    - `duty.*`, `suspend.*` and `remove.*`;
    - `list.suspended-row`, already present.
- test: `TicketRepliesTest` and `PermissionsDeclaredTest`.

**Steps**

- [ ] Write the failing tests: one reply test per new result case, and the permission declarations.
- [ ] Run `./gradlew :paper:test --tests "*TicketRepliesTest" --tests "*PermissionsDeclaredTest" --tests "*MessageKeysTest"` and expect FAIL: the replies, keys and permissions don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(command): add remove, duty, suspend and resume`.

---

## Task 8: Delivery for holds, requeues, suspensions, removals and duty

**Files**
- modify `EventDelivery`. Each event goes to these recipients, if they're online locally:

| Event | Recipients | Message |
|---|---|---|
| `HELD` | The other party | `alert.held-lead-away` (to the owner) or `alert.held-owner-away` (to the lead), with `<minutes>` |
| `HELD_REMINDER` | The other party | The same message, with the time left |
| `RESUMED` | Both parties | `alert.resumed` |
| `REQUEUED` | The owner, and the released handlers | `alert.requeued-owner`, with `<position>`, and `alert.requeued-handler` |
| `SUSPENDED`, `UNSUSPENDED` | The owner | `alert.suspended`, `alert.unsuspended` |
| `REMOVED` | The owner | `alert.removed` |
| `DUTY_CHANGED` | The staff member | `duty.back` when duty ended automatically |

  Every server also updates its `DutyCache` on `DUTY_CHANGED`.
- test: extend `EventDeliveryTest`.

**Steps**

- [ ] Write the failing tests:
  - `whenTheLeadIsAwayTheOwnerIsToldTheMinutesLeft`;
  - `aRequeueTellsTheOwnerTheirPlace`;
  - `dutyChangedUpdatesTheLocalCache`.
- [ ] Run `./gradlew :paper:test --tests "*EventDeliveryTest"` and expect FAIL: these events aren't handled yet.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(player): deliver hold, requeue, suspension, removal and duty alerts`.

---

## Task 9: Live verification (manual) and CLAUDE.md

**Checks** (record each as "not verified" until someone has done it):
- [ ] **Handler disconnects:** the handler quits. About 15 seconds later the owner is told "on hold, 10 minutes". Reminders arrive every minute. The handler rejoins within the grace period, and the ticket resumes with invulnerability back on.
- [ ] **Owner disconnects:** the owner quits and doesn't return. After the grace period the ticket is back at its original place, and the handler is told.
- [ ] **Server switch:** switching servers with `/server` or a transfer never puts a ticket on hold.
- [ ] **Restart:** stopping a server while its player is handling a ticket, then starting it again within the grace period, resumes the ticket.
- [ ] **Duty:**
  - `duty off 30m` stops new-ticket alerts;
  - `duty off` while leading is refused;
  - duty ends on its own after the time.
- [ ] **Suspension:** a staff member's own waiting ticket shows "suspended" while they handle someone else's, and returns to waiting when they close it.
- [ ] **Removal:** `remove <offline player>` from the console finishes their tickets.
- [ ] **Redis outage:** stopping Redis for 2 minutes puts nothing on hold.

**Then:**
- [ ] Update `CLAUDE.md` with the sweeper (D6), the debounce (D7) and how to tune them.
- [ ] Run `./gradlew build`.
- [ ] Commit: `docs: record piece 3 in CLAUDE.md`, listing each manual check as verified or not verified.

## Requirement coverage (piece 3)

| Requirement | Task |
|---|---|
| R8.1–R8.5 | 3, 4, 5, 8 |
| R8.6 | 3, 7 |
| R9.1–R9.4 | 1, 5, 6, 7 |
| R4.15–R4.17 | 3, 5, 7 |
| R3.2 (time left on hold) | 7 |
