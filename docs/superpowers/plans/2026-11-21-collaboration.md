# Tickets — Piece 4 (Collaboration) Implementation Plan

**Goal:** staff work together on tickets across the whole network.
- Staff move to an owner on another server with transfer packets, and get a return button afterwards.
- Leads can transfer a ticket to another staff member.
- Helpers and mentors can join a ticket.
- Leads can escalate a ticket to a higher staff tier.

**Spec:** D8, §4 V4, §5.5, §6 piece 4 rows.
**Builds on:** pieces 1–3. The piece 1 conventions apply.

**Events this piece adds** to `TicketEventType`, with matching `api` events:
- `TRANSFERRED` (`TicketTransferredEvent`, with `from()` and `to()`);
- `HELPER_JOINED` and `HELPER_LEFT` (`TicketHelperEvent`, with `helper()`);
- `ESCALATED` (`TicketEscalatedEvent`, with `from()`, `to()` and `tier()`);
- `ESCALATION_UNAVAILABLE` (`TicketEscalationUnavailableEvent`, with `tier()`).

---

## Task 1: The V4 schema and its mappers

**Files**
- create `V4__collaboration.sql` (spec §4 V4, verbatim).
- modify `TickersSchemaMigrator.MIGRATIONS` to add step 4.
- create `MentorshipMapper` and `ReturnPointMapper` pairs with their entities, wired into the session and database.
- modify `TicketHandlerMapper`: add `insertHelper`, `leave(ticketId, staff, time)` and `selectActiveHelping(staff)`.
- modify `AbstractDatabaseTest`'s truncate list.
- test: `CollaborationMappersTest`.

**Interfaces**

```java
public interface MentorshipMapper {
    void insert(@NotNull MentorshipEntity mentorship);
    int delete(@NotNull UUID mentorUuid, @NotNull UUID menteeUuid);
    boolean isMentorOf(@NotNull UUID mentorUuid, @NotNull UUID menteeUuid);
    @NotNull List<MentorshipEntity> selectAll();
}
public interface ReturnPointMapper {
    void upsertIfAbsent(@NotNull ReturnPointEntity point);   // INSERT IGNORE: the first move of a ticket wins (spec §5.5)
    @NotNull Optional<ReturnPointEntity> select(@NotNull UUID staffUuid);
    int delete(@NotNull UUID staffUuid);
}
```

**Steps**

- [ ] Write the failing tests:
  - `aSecondReturnPointDoesNotReplaceTheFirst`;
  - `aStaffMemberCannotHelpTwiceOnTheSameTicket`: the active-member unique index;
  - `mentorshipIsDirectional`.
- [ ] Run `./gradlew :paper:test --tests "*CollaborationMappersTest"` and expect FAIL: the tables and mappers don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(storage): add mentorship and return-point tables`.

---

## Task 2: Staff tiers

**Files**
- create:
  - `config/TierSettings.java` (hand-read) and `paper/src/main/resources/tiers.yml`;
  - `player/TierResolver.java`.
- modify:
  - `ProfileListener` and `PresenceHeartbeat`: write `staffTier` into `PlayerProfile` and `PresenceEntry.tier`;
  - `Reloader`: load `tiers.yml`.
- test: `TierSettingsTest`, `TierResolverTest`.

**Interfaces**

```java
public record Tier(@NotNull String id, @NotNull String name, @NotNull String permission) {}
public record TierSettings(@NotNull List<Tier> tiers) {                       // ordered, lowest first
    public static @NotNull TierSettings read(@NotNull ConfigurationNode root) throws ConfigurateException;   // rejects duplicate ids
    public @NotNull Optional<Tier> next(@NotNull String tierId);
}
public final class TierResolver { public static @NotNull Optional<Tier> tierOf(@NotNull TierSettings tiers, @NotNull Predicate<String> hasPermission) }  // highest held
```

**`tiers.yml`** has three tiers:
- `helper`: `tickers.tier.helper`;
- `moderator`: `tickers.tier.moderator`;
- `admin`: `tickers.tier.admin`.

These are declared in `paper-plugin.yml` with `default: false`.

**Steps**

- [ ] Write the failing tests:
  - `theHighestHeldTierWins`;
  - `nextOfTheTopTierIsEmpty`;
  - `duplicateTierIdsAreRejected`.
- [ ] Run `./gradlew :paper:test --tests "*Tier*"` and expect FAIL: the classes don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(player): add ordered staff tiers`.

---

## Task 3: Transitions for transfer, joining, leaving and escalation

**Files**
- modify `TicketTransitions`: add `transfer`, `joinAsHelper` and `leave`. Escalation is a transfer with a different event.
- modify `TicketRepository`: `ledBy` and the `lead` field read the active lead row (unchanged); add `helpersOf` and `helpingOn`.
- test: `TicketTransitionsCollaborationTest`.

**Interfaces**

```java
public sealed interface TransferResult { record Transferred(@NotNull Ticket ticket, @NotNull UUID from, @NotNull UUID to) implements TransferResult {}
    record NotLeading() implements TransferResult {} record TargetIsOwner() implements TransferResult {}
    record TargetBusy() implements TransferResult {} record TargetOwnTicketHandled() implements TransferResult {} }
public sealed interface JoinResult { record Joined(@NotNull Ticket ticket) implements JoinResult {}
    record NotMentor() implements JoinResult {} record OwnTicket() implements JoinResult {}
    record AlreadyOnTicket() implements JoinResult {} record OwnTicketHandled() implements JoinResult {}
    record NoActiveTicket() implements JoinResult {} }
/** Presence and duty checks (TargetOffline, TargetOffDuty, NotStaff) happen in the service before this call. */
public @NotNull TransferResult transfer(long ticketId, @NotNull UUID from, @NotNull UUID to);
public @NotNull JoinResult joinAsHelper(long ticketId, @NotNull UUID helper, boolean mayJoinAny);
public @NotNull Optional<Ticket> leave(@NotNull UUID helper);
```

**What `transfer` does, in one transaction:**
1. check that `from` is the active lead;
2. check that `to` isn't the owner, and run the R4.17 check for `to`;
3. `leave` the old lead's row;
4. insert a new `LEAD` row for `to`. A duplicate on the lead index means `TargetBusy`.

The stage doesn't change: the ticket stays `IN_PROGRESS` or `ON_HOLD`.

**Steps**

- [ ] Write the failing tests:
  - `aTransferMovesTheLeadAndKeepsThePreviousLeadAsAClosedRow`, so `CreditPolicy` later credits that row as `PRIOR_LEAD`;
  - `aTransferToTheOwnerIsRefused`;
  - `aTransferToSomeoneLeadingAnotherTicketIsTargetBusy`;
  - `aMentorOfTheLeadMayJoinAndAStrangerMayNot`;
  - `joiningYourOwnTicketIsRefused`;
  - `aHelperMayLeadAnotherTicketAtTheSameTime` (R4.4 counts leads only);
  - `StageAgreement` after each test.
- [ ] Run `./gradlew :paper:test --tests "*TicketTransitionsCollaborationTest"` and expect FAIL: the transitions don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(ticket): add transfer, helpers and leaving`.

---

## Task 4: Moving between servers, arrival and the return point

**Files**
- create:
  - `network/ArrivalStore.java` (Redis);
  - `player/Mover.java`;
  - `player/ArrivalListener.java`;
  - `player/ReturnService.java`.
- test: `ArrivalStoreTest` (Redis), `MoverTest`, through seams.

**Interfaces**

```java
public record Arrival(long ticketId, @NotNull UUID target) {}
public final class ArrivalStore {
    public void put(@NotNull UUID mover, @NotNull Arrival arrival);          // SET tickers:arrival:<uuid> … EX 60
    public @NotNull Optional<Arrival> take(@NotNull UUID mover);              // GETDEL
}
/** What Mover needs from the server, so tests need no Player. */
public interface MoveTarget {
    @NotNull String serverId(); boolean isLocal(@NotNull UUID player);
    void teleportLocally(@NotNull UUID mover, @NotNull UUID target);
    void transfer(@NotNull UUID mover, @NotNull String host, int port);
    void saveReturnPoint(@NotNull UUID mover);                               // current location → ReturnPoint (first move only)
}
public sealed interface MoveResult { record Teleported() implements MoveResult {} record Transferring(@NotNull String server) implements MoveResult {}
    record OwnerOffline() implements MoveResult {} record UnknownServer(@NotNull String server) implements MoveResult {} }
public final class Mover {
    public Mover(@NotNull Presence presence, @NotNull ArrivalStore arrivals, @NotNull AtomicReference<NetworkSettings> network, @NotNull MoveTarget target)
    public @NotNull MoveResult moveTo(@NotNull UUID mover, @NotNull UUID owner, long ticketId);
}
public final class ReturnService {
    /** Offers the clickable "Return" line (handling.return-offer) when handling ends and a return point exists; /ticket return performs it. */
    public @NotNull CompletableFuture<ReturnResult> returnBack(@NotNull UUID staff);
}
```

- **Arriving:** `ArrivalListener` handles `PlayerJoinEvent`. If `take` finds an arrival and the target is local, it teleports the player one tick after they join, so they're fully spawned in first.
- **Staying in the arrival server:** `StaffEffects` reapplication (piece 1) runs as well, which keeps invulnerability.
- **Returning:** `ReturnService` transfers the staff member when the return point is on another server. It writes its own arrival entry, `Arrival(-1, self)`, plus the stored location. The arrival handler then teleports them to the saved coordinates, through a separate `tickers:return:<uuid>` key.

**Steps**

- [ ] Write the failing tests:
  - `ArrivalStoreTest.anArrivalIsTakenOnce`;
  - `ArrivalStoreTest.anArrivalExpires`;
  - `MoverTest.anOwnerOnThisServerIsTeleportedToDirectly`;
  - `MoverTest.anOwnerElsewhereSavesAReturnPointWritesAnArrivalAndTransfers`;
  - `MoverTest.aServerMissingFromNetworkYmlIsUnknownServer`;
  - `MoverTest.anOfflineOwnerIsOwnerOffline`.
- [ ] Run `./gradlew :paper:test --tests "*ArrivalStoreTest" --tests "*MoverTest"` and expect FAIL: the classes don't exist.
- [ ] Implement them. `BukkitMoveTarget` uses `Player#transfer(host, port)` and `Player#teleportAsync`. It's verified by hand in Task 8.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(player): move staff across servers with transfer packets, and return them`.

---

## Task 5: Services for transfer, joining, mentors and escalation

**Files**
- modify `TicketService`: add `transfer`, `join`, `leave`, `escalate`, `escalationCandidates` and `tp` (now through `Mover`); auto-teleport on claim uses `Mover`.
- create `collab/MentorService.java`.
- test: `CollaborationServiceTest`.

**Interfaces**

```java
public sealed interface EscalateResult { record Escalated(@NotNull Ticket ticket, @NotNull UUID to, @NotNull Tier tier) implements EscalateResult {}
    record NoHigherTier() implements EscalateResult {} record NoneAvailable(@NotNull Tier tier) implements EscalateResult {}
    record Refused(@NotNull TransferResult reason) implements EscalateResult {} }
public @NotNull CompletableFuture<List<UUID>> escalationCandidates(@NotNull UUID lead);   // next tier up; present, onDuty, not leading, not the owner, not own-ticket-handled
public @NotNull CompletableFuture<EscalateResult> escalate(@NotNull UUID lead, @NotNull UUID to);
public final class MentorService {
    public @NotNull CompletableFuture<Boolean> add(@NotNull UUID mentor, @NotNull UUID mentee, @NotNull Optional<UUID> by);
    public @NotNull CompletableFuture<Boolean> remove(@NotNull UUID mentor, @NotNull UUID mentee);
    public @NotNull CompletableFuture<List<MentorshipEntry>> list();
}
```

**Checks before a transfer** (each its own result in `TicketReplies`), using presence and duty:
- `TargetOffline`;
- `TargetOffDuty`;
- `NotStaff`, when the target's presence `staff` is false.

**When there's no one to escalate to:** `escalate` with no candidates publishes `ESCALATION_UNAVAILABLE` (R13.4), with the tier.

**Steps**

- [ ] Write the failing tests:
  - `candidatesAreOnlyTheNextTierUpWhoAreFree`;
  - `escalatingWithNobodyAvailablePublishesUnavailable`;
  - `aTransferToAnOffDutyStaffMemberIsTargetOffDuty`;
  - `aTransferToSomeoneNotStaffIsNotStaff`.
- [ ] Run `./gradlew :paper:test --tests "*CollaborationServiceTest"` and expect FAIL: the services don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(collab): add transfer, join, mentor and escalation services`.

---

## Task 6: Dialogs and commands for piece 4

**Files**
- create `dialog/EscalateModel.java`, `EscalateBuilder.java` and `MentorDialogs.java`, plus `DialogRenderer.escalate(...)` and `DialogRenderer.mentors(...)`.
- modify:
  - `TicketCommand`, adding `return`, `transfer <staff>`, `join <player>`, `leave`, `escalate` (opens the dialog) and `mentor add|remove|list …`;
  - `Permissions` and `paper-plugin.yml`;
  - `TicketReplies`;
  - `messages.yml` and `MessageKeys`, adding `transfer.*`, `join.*`, `leave.*`, `escalate.*`, `mentor.*`, `handling.return-offer`, `handling.returned` and `claim.owner-offline`;
  - `info`: list the helpers.
- test: `EscalateBuilderTest`, `TicketRepliesTest` and `PermissionsDeclaredTest`.

**Steps**

- [ ] Write the failing tests:
  - `EscalateBuilderTest.candidatesAreListedWithTheirServer`;
  - `EscalateBuilderTest.noCandidatesShowsTheUnavailableNotice`;
  - one reply test per new result case;
  - the permission declarations.
- [ ] Run `./gradlew :paper:test --tests "*EscalateBuilderTest" --tests "*TicketRepliesTest" --tests "*PermissionsDeclaredTest" --tests "*MessageKeysTest"` and expect FAIL: the builder, replies and keys don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(command): add transfer, join, leave, escalate, mentor and return`.

---

## Task 7: Delivery for collaboration events, and effects for helpers

**Files**
- modify `EventDelivery`. Each event goes to these recipients, if they're online locally:

| Event | Recipients | Message |
|---|---|---|
| `TRANSFERRED` | The owner; the new lead; all staff | `alert.claimed-owner`, with the new lead; `transfer.received`; `alert.claimed-staff` |
| `HELPER_JOINED` | The owner and the lead | `alert.helper-joined` |
| `HELPER_LEFT` | The owner and the lead | `alert.helper-left` |
| `ESCALATED` | The owner; the new lead | `alert.escalated-owner`, with the tier name; `escalate.received` |
| `ESCALATION_UNAVAILABLE` | The lead | `escalate.none-available` |

- modify `StaffEffects`: helpers get the same effects as leads (R10.4), started on `HELPER_JOINED` on the helper's own server and stopped on `HELPER_LEFT` or when the ticket ends.
- test: `EventDeliveryTest` and `StaffEffectsTest`.

**Steps**

- [ ] Write the failing tests:
  - `aTransferTellsTheOwnerTheNewHandler`;
  - `aJoiningHelperIsMadeInvulnerableOnTheirServer`;
  - `escalationUnavailableTellsOnlyTheLead`.
- [ ] Run `./gradlew :paper:test --tests "*EventDeliveryTest" --tests "*StaffEffectsTest"` and expect FAIL: these events aren't handled yet.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(player): deliver collaboration alerts and give helpers effects`.

---

## Task 8: Live verification (manual) and CLAUDE.md

**Before checking:** set `accepts-transfers=true` in both test servers' `server.properties`.

**Checks** (record each as "not verified" until someone has done it):
- [ ] **Claim across servers:** claiming a ticket whose owner is on `survival`, while standing on `lobby`, transfers the staff member to `survival` and teleports them to the owner. Invulnerability is on.
- [ ] **Return:** `/ticket close` offers **Return**. Clicking it takes them back to `lobby`, at the saved coordinates.
- [ ] **Transfer:** `/ticket transfer <staff>` tells the owner the new handler. A transfer to an off-duty staff member gives "off duty".
- [ ] **Helpers:** after `mentor add A B`, A can `/ticket join` B's ticket. A stranger can't. Helpers get invulnerability.
- [ ] **Escalation:** the escalate dialog lists only free moderators for a ticket handled by a helper-tier staff member. With none free, the lead is told.
- [ ] **No accidental holds:** switching servers through a transfer never puts the ticket on hold (piece 3's debounce).

**Then:**
- [ ] Update `CLAUDE.md` with transfer packets (D8), the `accepts-transfers` requirement, tiers and mentors.
- [ ] Run `./gradlew build`.
- [ ] Commit: `docs: record piece 4 in CLAUDE.md`, listing each manual check as verified or not verified.

## Requirement coverage (piece 4)

| Requirement | Task |
|---|---|
| R4.5, R4.9 (across servers), R12.2, R12.5 | 4, 5 |
| R4.12 | 3, 5, 6 |
| R10.1–R10.5 | 1, 3, 5, 6, 7 |
| R13.1–R13.4 | 2, 5, 6, 7 |
| R2.6, R4.17 (join, transfer and escalation targets) | 3, 5 |
