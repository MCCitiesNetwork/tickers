# Tickets — Piece 2 (Stats and Shop) Implementation Plan

**Goal:** staff performance stats and the rewards shop, with no player feedback.
- Finished tickets are credited to the staff who handled them.
- Staff get stats, a leaderboard and a history of finished tickets.
- Staff earn points for resolving and rejecting tickets, and spend them on rewards in a shop.

**Scope change (21 November 2026):** player feedback was removed. There's no rating prompt, no awaiting-feedback stage and no satisfaction figure. This plan replaces `2026-11-21-feedback-and-shop.md`.

**Spec:** [`docs/superpowers/specs/2026-11-19-tickets-design.md`](../specs/2026-11-19-tickets-design.md): D12–D14, §4 V2, §5.2 (close and reject), §5.3, §6 piece 2 rows.
**Builds on:** piece 1 ([`2026-11-21-core.md`](2026-11-21-core.md)). Every convention listed there applies here too.

**Already built before the scope change, and reworked by Task 1:** the first V2 migration and its mappers, which included ratings, and the `review` settings.

**Events this piece adds:** `POINTS_EARNED` (`PointsEarnedEvent`, with `staff()`, `points()` and `balance()`). The existing `CLOSED` and `REJECTED` events gain the credited staff in their data.

---

## Task 1: Remove feedback from what is already built

**Files**
- modify:
  - `api` `TicketStage`: remove `AWAITING_FEEDBACK`.
  - `api` `TicketOutcome`: it becomes `RESOLVED`, `CANCELLED`, `REJECTED`, `DROPPED`, `REMOVED`.
  - `V1__core.sql`: update the stage and outcome comments.
  - `V2__feedback_and_shop.sql`: rename it to `V2__stats_and_shop.sql`, with the spec §4 V2 block, and update its `MigrationStep`. Nothing is deployed, so the file may be replaced.
  - mappers:
    - delete `TicketFeedbackMapper`, `MariaTicketFeedbackMapper` and `DuePromptEntity`;
    - `TicketCreditMapper` becomes `insert(ticketId, staffUuid, role, kind, creditedTime)`, `selectStaff(ticketId)`, `countKind(staffUuid, kind)` and `leaderboard(limit)`;
    - `StaffCountsEntity` becomes `(staffUuid, resolved, rejected)`.
  - `TicketTransitions`: `closeUnrated` is renamed `close` and uses outcome `RESOLVED`. The R4.17 check drops `AWAITING_FEEDBACK`.
  - `TicketService.stats`, `StatsResult`, `TicketReplies.stats` and `StatusResult` handling: no awaiting-feedback count and no satisfaction.
  - `messages.yml`: remove `stage.awaiting-feedback`, `stats.awaiting-feedback`, `stats.satisfaction` and `stats.satisfaction-none`. Regenerate `MessageKeys`.
  - `TicketSettings`: remove `review`. Delete `ReviewSettings`, and its block in `settings.yml`.
  - `ShopSettings` and `shop.yml`: the point settings become `points.resolve` and `points.reject`.
  - `AbstractDatabaseTest`: update the truncate list.
- test: update `FeedbackMappersTest` (renamed `CreditMappersTest`), `ShopMappersTest`, `TicketTransitionsTest`, `TicketServiceTest`, `TicketRepliesTest`, `BundledConfigTest`, `ShopSettingsTest` and `TicketTest`.

**Steps**

- [ ] Write the failing tests:
  - `CreditMappersTest.countsIgnoreCreditsBeforeAReset`: three `RESOLVED` credits at 10:00, a reset at 11:00, then one `REJECTED` at 12:00. `countKind` gives resolved 0 and rejected 1.
  - `CreditMappersTest.theLeaderboardOrdersByTotalThenByResolved`.
  - `TicketTransitionsTest.closingFinishesTheTicketAsResolved`.
  - `TicketTest.onlyAFinishedTicketIsNotOpen`: still holds with five stages.
  - `ShopSettingsTest`: `pointsResolve()` is 1 and `pointsReject()` is 1.
- [ ] Run `./gradlew build` and expect FAIL: the new names don't exist.
- [ ] Implement.
- [ ] Run `./gradlew build` and expect PASS.
- [ ] Commit: `refactor: remove player feedback from the model, schema and settings`.

---

## Task 2: Credits and points when a ticket is resolved or rejected

**Files**
- create:
  - `ticket/CreditPolicy.java`, which is pure;
  - `storage/PointsLedger.java`, which works inside the caller's session.
- modify:
  - `TicketTransitions`: `close` and `reject` take the credit mode and write credits and points. Their results carry who was credited and what they earned.
  - `TicketService`: pass the settings, and publish `POINTS_EARNED`.
  - `TicketEventType`: add `POINTS_EARNED`.
  - `api`: add `PointsEarnedEvent`.
  - `TicketEventMessage`: a `CREDITED` data key holding the credited UUIDs, comma-separated.
- test: `CreditPolicyTest`, `TicketTransitionsCreditTest` (database).

**Interfaces**

```java
public final class CreditPolicy {
    /** Who is credited with a resolved ticket (D12): ALL_HANDLERS → each distinct staff member (the current lead LEAD, other leads PRIOR_LEAD, helpers HELPER); LEAD_ONLY → the current lead. */
    public static @NotNull List<Credit> resolved(@NotNull List<HandlerRow> handlers, @NotNull UUID currentLead, @NotNull CreditMode mode);
    public record HandlerRow(@NotNull UUID staff, @NotNull String role) {}
    public record Credit(@NotNull UUID staff, @NotNull String role) {}
}
public final class PointsLedger {
    public PointsLedger(@NotNull AtomicReference<ShopSettings> shop)
    /** In the caller's transaction: adds points and a ledger row per staff member. Does nothing when the shop is off or the amount is 0. @return each staff member's new balance */
    @NotNull Map<UUID, Long> earn(@NotNull SqlSessionWrapper session, @NotNull Collection<UUID> staff, @NotNull String kind, long points, long ticketId, @NotNull Instant now);
}
// FinishResult.Finished and RejectResult.Rejected gain: @NotNull List<UUID> credited, @NotNull Map<UUID, Long> balances, long pointsEach
public @NotNull FinishResult close(@NotNull UUID lead, @NotNull CreditMode mode);
public @NotNull RejectResult reject(long ticketId, @Nullable UUID staff, @NotNull String reason);
```

**What `close` does, in one transaction (spec §5.2):**
1. find the lead's ticket and read every handler row;
2. `finish` from `IN_PROGRESS`, with outcome `RESOLVED`;
3. insert one `TicketCredit` row per credit, with kind `RESOLVED`;
4. `PointsLedger.earn(…, "EARN_RESOLVE", points.resolve, …)`;
5. commit.

**What `reject` does:** `finish` from `WAITING` with outcome `REJECTED`. When a staff member rejected it, it also writes a `REJECTER` credit with kind `REJECTED`, and `earn(…, "EARN_REJECT", points.reject, …)`. A rejection from the console credits nobody.

**Steps**

- [ ] Write the failing tests:

```java
class CreditPolicyTest {

    @Test
    void allHandlersCreditsEveryDistinctStaffWithTheirRole() {
        UUID lead = UUID.randomUUID();
        UUID helper = UUID.randomUUID();
        UUID earlier = UUID.randomUUID();
        List<CreditPolicy.HandlerRow> rows = List.of(new CreditPolicy.HandlerRow(earlier, "LEAD"),
                new CreditPolicy.HandlerRow(lead, "LEAD"), new CreditPolicy.HandlerRow(helper, "HELPER"));

        List<CreditPolicy.Credit> credits = CreditPolicy.resolved(rows, lead, CreditMode.ALL_HANDLERS);

        Assertions.assertEquals(Set.of(new CreditPolicy.Credit(lead, "LEAD"), new CreditPolicy.Credit(helper, "HELPER"),
                new CreditPolicy.Credit(earlier, "PRIOR_LEAD")), Set.copyOf(credits));
    }

    @Test
    void leadOnlyCreditsJustTheCurrentLead() { … }

    @Test
    void aStaffMemberWhoLedTwiceIsCreditedOnce() { … }
}
```

  - `TicketTransitionsCreditTest.closingCreditsTheLeadAndEarnsOnePoint`: open, claim, close. There's one credit of kind `RESOLVED`, the balance is 1, there's an `EARN_RESOLVE` ledger row, and `StageAgreement` holds.
  - `TicketTransitionsCreditTest.rejectingCreditsTheRejecterAndEarnsOnePoint`.
  - `TicketTransitionsCreditTest.aConsoleRejectionCreditsNobody`.
  - `TicketTransitionsCreditTest.withTheShopOffCreditsAreWrittenButNoPointsAreEarned`.
  - `TicketTransitionsCreditTest.droppingCreditsNobody`.
- [ ] Run `./gradlew :paper:test --tests "*CreditPolicyTest" --tests "*TicketTransitions*"` and expect FAIL: credits don't exist.
- [ ] Implement.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(ticket): credit staff and earn points for resolved and rejected tickets`.

---

## Task 3: Stats, leaderboard, history and reset

**Files**
- create: `storage/StatsStore.java`, `stats/StatsService.java`, `stats/StaffStats.java`, `stats/HistoryPage.java`, `stats/HistoryEntry.java`.
- modify: `TicketResolutionMapper`, adding `selectFinishedPage(offset, limit)` and using the existing `countFinished()`.
- test: `StatsServiceTest` (database).

**Interfaces**

```java
public record StaffStats(@NotNull UUID staff, int resolved, int rejected) { public int total(); }
public record HistoryEntry(@NotNull Ticket ticket, @NotNull TicketOutcome outcome, @NotNull Instant finishedTime,
                           @NotNull Optional<UUID> finishedBy, @NotNull List<UUID> handlers, @NotNull Optional<String> rejectReason) {}
public record HistoryPage(@NotNull List<HistoryEntry> entries, int page, int pages) {}
public final class StatsService {
    public @NotNull CompletableFuture<StaffStats> staffStats(@NotNull UUID staff);
    public @NotNull CompletableFuture<List<StaffStats>> leaderboard(int count);
    public @NotNull CompletableFuture<HistoryPage> history(int page);
    public @NotNull CompletableFuture<Void> reset(@NotNull UUID staff, @NotNull Optional<UUID> by);
}
```

**Steps**

- [ ] Write the failing tests:
  - `aStaffMembersStatsCountResolvedAndRejectedTickets`;
  - `theLeaderboardOrdersByTotalThenByResolved`;
  - `aResetZeroesStatsButKeepsHistoryAndPoints` (R7.16);
  - `historyListsFinishedTicketsNewestFirstWithTheirHandlers`.
- [ ] Run `./gradlew :paper:test --tests "*StatsServiceTest"` and expect FAIL: `StatsService` doesn't exist.
- [ ] Implement.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(stats): add staff stats, leaderboard, history and reset`.

---

## Task 4: The points service and the shop dialog

**Files**
- create:
  - `storage/PointsStore.java`;
  - `shop/PointsService.java`, `shop/PurchaseResult.java`, `shop/AdjustResult.java`, `shop/LedgerLine.java`;
  - `dialog/ShopModel.java`, `ShopBuilder.java`, `ShopDialogs.java`;
  - `DialogRenderer.shop(...)` and `DialogRenderer.confirm(...)`.
- test: `PointsServiceTest` (database), `ShopBuilderTest`.

**Interfaces**

```java
public sealed interface PurchaseResult { record Bought(@NotNull ShopReward reward, long balanceAfter) implements PurchaseResult {}
    record NotEnough(long needed) implements PurchaseResult {} record ShopClosed() implements PurchaseResult {}
    record NoSuchReward(@NotNull String id) implements PurchaseResult {} }
public sealed interface AdjustResult { record Adjusted(long balanceAfter) implements AdjustResult {}
    record WouldGoNegative(long balance) implements AdjustResult {} }
public final class PointsService {
    public @NotNull CompletableFuture<Long> balance(@NotNull UUID staff);
    /** Conditional debit plus a PURCHASE ledger row, in one transaction (D14). The caller runs the reward's commands on the main thread on Bought. */
    public @NotNull CompletableFuture<PurchaseResult> purchase(@NotNull UUID staff, @NotNull String rewardId);
    public @NotNull CompletableFuture<AdjustResult> adjust(@NotNull UUID staff, long delta, @NotNull Optional<UUID> by, @NotNull String note);
    public @NotNull CompletableFuture<List<LedgerLine>> log(@NotNull UUID staff, int page);
    public @NotNull CompletableFuture<List<LedgerLine>> purchases(int page);
}
```

**How the dialogs work (spec §5.3):**
- **The shop** lists each reward with its name, tooltip and cost, filtered by the reward's permission.
- **Clicking a reward** opens the confirmation (R7.13), which shows the cost and the balance afterwards.
- **After a purchase,** the reward's commands run as the console on the main thread, with `<player>` and `<uuid>` filled in.

**Steps**

- [ ] Write the failing tests:
  - `PointsServiceTest.concurrentPurchasesNeverOverspend`, repeated 10 times: a balance of 10, and five threads each buying a reward that costs 3. Exactly 3 succeed, and the balance ends at 1.
  - `PointsServiceTest.anAdjustmentBelowZeroIsRefusedAndRecordsNothing`.
  - `PointsServiceTest.everyPurchaseAndAdjustmentWritesALedgerRow`.
  - `PointsServiceTest.buyingWithTheShopOffIsShopClosed`.
  - `ShopBuilderTest.aRewardTheStaffMemberCannotAffordIsMarked`.
  - `ShopBuilderTest.aRewardBehindAPermissionIsHidden`.
- [ ] Run `./gradlew :paper:test --tests "*PointsServiceTest" --tests "*ShopBuilderTest"` and expect FAIL: the classes don't exist.
- [ ] Implement.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(shop): add points, purchases, adjustments and the shop dialog`.

---

## Task 5: Commands, permissions and messages

**Files**
- modify:
  - `TicketCommand`:
    - `stats` with no name also shows the sender's own numbers when they are staff;
    - `stats <name>`, `top [count]`, `history [page]` and `reset <name> [confirm]`;
    - `shop`, `points [name]`, `points log [name]`, `points add <name> <amount> <reason…>` and `points remove <name> <amount> <reason…>`.
  - `Permissions` and `paper-plugin.yml`: `stats.others`, `top`, `history`, `reset`, `shop`, `points`, `points.others`, `points.log` and `points.adjust`.
  - `TicketReplies`, `messages.yml` and `MessageKeys`.
- test: extend `TicketRepliesTest` and `PermissionsDeclaredTest`.

**How the commands behave:**
- **Names:** the commands are plain words: `stats`, `top`, `reset`. No abbreviations.
- **Hidden with the shop off:** `shop` and `points …` are registered only while the shop is on. They are checked again each time Paper rebuilds the command tree, so switching the shop on or off takes effect at reload.
- **`reset` in game:** without `confirm`, it opens a confirmation dialog.
- **`reset` on the console:** it needs `confirm`.

**Messages to add:**
- `staff-stats.*`: header, resolved, rejected, total.
- `top.*`: header, row, empty.
- `history.*`: header, row, empty.
- `reset.*`: confirm, done.
- `shop.*`: the dialog texts.
- `points.*`: balance, earned (R7.10), not-enough, bought, adjusted, would-go-negative, shop-closed and the log rows.

**Steps**

- [ ] Write the failing tests: one reply test per new result case, and the permission declarations.
- [ ] Run `./gradlew :paper:test --tests "*TicketRepliesTest" --tests "*PermissionsDeclaredTest" --tests "*MessageKeysTest"` and expect FAIL: the replies, keys and permissions don't exist.
- [ ] Implement.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(command): add staff stats, top, history, reset, shop and points`.

---

## Task 6: Telling staff about points

**Files**
- modify `EventDelivery`: on `POINTS_EARNED`, tell that staff member, if they're online on this server, with `points.earned`. It fires `PointsEarnedEvent`.
- test: extend `EventDeliveryTest`.

**Steps**

- [ ] Write the failing test: `pointsEarnedGoesOnlyToThatStaffMember`.
- [ ] Run `./gradlew :paper:test --tests "*EventDeliveryTest"` and expect FAIL: the event isn't handled yet.
- [ ] Implement.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(player): tell staff when they earn points`.

---

## Task 7: Live verification (manual) and CLAUDE.md

**Checks** (record each as "not verified" in `docs/verification/piece-2-stats-and-shop.md` until someone has done it):
- [ ] Closing a ticket tells the owner it was resolved, and the owner is asked nothing.
- [ ] The handler sees `+1 point`, and `/ticket points` goes up by 1.
- [ ] Rejecting a ticket gives the staff member who rejected it `+1 point`.
- [ ] `/ticket stats` shows the server-wide counts, plus your own resolved and rejected counts when you're staff. `/ticket stats <name>` shows another staff member's.
- [ ] `/ticket top` ranks staff by total.
- [ ] `/ticket shop`:
  - buying the cookie reward gives 16 cookies;
  - buying with too few points says how many more are needed;
  - setting `enabled: false` and reloading removes `/ticket shop` and `/ticket points`.
- [ ] `/ticket reset <name>` asks for confirmation. Afterwards their stats are 0, while `history` and `points` are unchanged.

**Then:**
- [ ] Update `CLAUDE.md` with credits (D12), points (D14) and the shop on/off switch.
- [ ] Run `./gradlew build`.
- [ ] Commit: `docs: record piece 2 in CLAUDE.md`.

## Requirement coverage (piece 2)

| Requirement | Task |
|---|---|
| R4.14 (close finishes; owner told, not asked) | 1 |
| R6.7 | 1, 3 |
| R7.1–R7.5 | 3, 5 |
| R7.7 | 2 |
| R7.8–R7.16 | 1, 2, 4, 5, 6 |
| R3.4 | 1 |
