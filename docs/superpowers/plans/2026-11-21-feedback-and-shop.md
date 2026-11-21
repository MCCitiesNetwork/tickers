# Tickets — Piece 2 (Feedback, Stats and Shop) Implementation Plan

**Goal:** ratings, staff performance stats and the rewards shop.
- Closed tickets wait for the owner's rating, with reminders.
- Ratings and points are credited to the right staff.
- Staff get stats, a leaderboard and history.
- Points can be spent on rewards in a shop.

**Spec:** [`docs/superpowers/specs/2026-11-19-tickets-design.md`](../specs/2026-11-19-tickets-design.md): D12–D14, §4 V2, §5.3, §6 piece 2 rows.
**Builds on:** piece 1 ([`2026-11-21-core.md`](2026-11-21-core.md)). Every convention listed there applies here too.

**Events this piece adds** to `TicketEventType`, with matching `api` events:
- `RATING_REQUESTED` (`TicketRatingRequestedEvent`);
- `RATED` (`TicketRatedEvent`, with `rating()`: `UP` or `DOWN`);
- `DISMISSED` (`TicketDismissedEvent`);
- `POINTS_EARNED` (`PointsEarnedEvent`, with `staff()`, `points()` and `balance()`).

---

## Task 1: The V2 schema and its mappers

**Files**
- create `paper/src/main/resources/sql/migrations/V2__feedback_and_shop.sql` (spec §4 V2, verbatim).
- modify `TickersSchemaMigrator.MIGRATIONS` to add `new MigrationStep(2, "feedback and shop", "V2__feedback_and_shop.sql")`.
- create (in `storage/`), each as a neutral plus `Maria…` pair with its entity:
  - `TicketFeedbackMapper`;
  - `TicketCreditMapper`;
  - `StatsResetMapper`;
  - `ShopBalanceMapper`;
  - `PointLedgerMapper`.
- modify `SqlSessionWrapper`, `MariaSqlSession` and `MariaDatabase`, plus the truncate list in `AbstractDatabaseTest`.
- test: `FeedbackMappersTest`, `ShopMappersTest`.

**Interfaces**

```java
public interface TicketFeedbackMapper {
    void insert(@NotNull TicketFeedbackEntity feedback);
    @NotNull Optional<TicketFeedbackEntity> selectByTicket(long ticketId);
    /** Awaiting-feedback tickets owned by any of these players, whose last prompt is before {@code promptBefore} (or never). */
    @NotNull List<TicketFeedbackEntity> selectDuePrompts(@NotNull Collection<UUID> owners, @NotNull Instant promptBefore);
    int touchPrompt(long ticketId, @NotNull Instant when);
}
public interface TicketCreditMapper {
    void insert(@NotNull TicketCreditEntity credit);
    @NotNull List<TicketCreditEntity> selectByTicket(long ticketId);
    int rate(long ticketId, @Nullable String rating, @NotNull Instant ratedTime);            // all credit rows of the ticket
    /** Up and down counts for one staff member, counting only ratings after their reset (if any). */
    @NotNull StaffRatingCounts countsFor(@NotNull UUID staffUuid);
    @NotNull List<StaffRatingCounts> leaderboard(int offset, int limit);                    // ORDER BY up DESC, satisfaction DESC, staffUuid
}
public record StaffRatingCounts(@NotNull UUID staffUuid, int up, int down) {}              // public: used by services
public interface StatsResetMapper { void upsert(@NotNull StatsResetEntity reset); }
public interface ShopBalanceMapper {
    @NotNull Optional<Long> selectPoints(@NotNull UUID staffUuid);
    void add(@NotNull UUID staffUuid, long points);                                          // INSERT … ON DUPLICATE KEY UPDATE points = points + ?
    /** Conditional debit (D14). @return 1 when debited, 0 when the balance was too low or absent */
    int debit(@NotNull UUID staffUuid, long points);
}
public interface PointLedgerMapper {
    void insert(@NotNull PointLedgerEntity entry);
    @NotNull List<PointLedgerEntity> selectByStaff(@NotNull UUID staffUuid, int offset, int limit);  // newest first
    @NotNull List<PointLedgerEntity> selectPurchases(int offset, int limit);
}
```

**Steps**

- [ ] Write the failing tests:
  - `FeedbackMappersTest.creditCountsIgnoreRatingsBeforeAReset`: three `UP` credits rated at 10:00, then a reset at 11:00, then one `DOWN` at 12:00. `countsFor` gives up 0 and down 1.
  - `FeedbackMappersTest.duePromptsSkipOwnersPromptedRecently`.
  - `ShopMappersTest.aDebitLargerThanTheBalanceChangesNothing`: a balance of 2 and a debit of 3 returns 0, and the balance stays 2.
  - `ShopMappersTest.theBalanceCheckConstraintRejectsANegativeBalance`: a raw `UPDATE ShopBalance SET points = -1` throws `SQLException`.
- [ ] Run `./gradlew :paper:test --tests "*MappersTest"` and expect FAIL: the tables and mappers don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(storage): add the feedback, credit, stats-reset and shop tables`.

---

## Task 2: Settings for feedback, credits and the shop

**Files**
- modify:
  - `TicketSettings`, adding `@Setting("credit-mode") @Required @NotNull CreditMode creditMode` (enum `ALL_HANDLERS` or `LEAD_ONLY`) and `@Setting("review") @Required @NotNull ReviewSettings review`;
  - `settings.yml`, adding `credit-mode: ALL_HANDLERS` and `review: {reminder-seconds: 60}`.
- create:
  - `config/ReviewSettings.java` (`reminderSeconds`, with 0 meaning 60);
  - `config/ShopSettings.java`, `ShopReward.java` (hand-read);
  - `paper/src/main/resources/shop.yml`.
- modify `Reloader`, to load and swap `shop.yml` too.
- test: extend `BundledConfigTest`, and add `ShopSettingsTest`.

**Interfaces**

```java
public record ShopReward(@NotNull String id, @NotNull String name, @NotNull String colour, @NotNull String tooltip,
                         long cost, @NotNull Optional<String> permission, @NotNull List<String> commands) {}
public record ShopSettings(boolean enabled, long pointsClose, long pointsThumbsUp, @NotNull List<ShopReward> rewards) {
    public static @NotNull ShopSettings read(@NotNull ConfigurationNode root) throws ConfigurateException;  // rejects cost < 1, empty commands
}
```

**`shop.yml`** has:
- `enabled: true`;
- `points: {close: 1, thumbs-up: 2}`;
- two example rewards:
  - `cookie`: cost 3, `give <player> cookie 16`;
  - `money`: cost 10, `eco give <player> 500`.

**Steps**

- [ ] Write the failing tests:
  - `ShopSettingsTest.theBundledShopParses`;
  - `ShopSettingsTest.aRewardWithNoCommandsIsRejectedWithItsPath`;
  - `BundledConfigTest`: `creditMode` is `ALL_HANDLERS` and `review().reminderSeconds()` is 60.
- [ ] Run `./gradlew :paper:test --tests "*.config.*"` and expect FAIL: the settings don't exist yet.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(config): add feedback, credit and shop settings`.

---

## Task 3: Close goes to awaiting feedback, writing credits and close points

**Files**
- modify:
  - `TicketTransitions`: `closeUnrated` is replaced by `close`;
  - `TicketService.close`;
  - `TicketEventType`, adding `RATING_REQUESTED`;
  - `api` `TicketRatingRequestedEvent`.
- create: `ticket/CreditPolicy.java` (pure), `shop/PointsLedger.java`, which runs inside the caller's session.
- test: `CreditPolicyTest`, `TicketTransitionsCloseTest` (database).

**Interfaces**

```java
public final class CreditPolicy {
    /** Who is credited, from every handler row of the ticket (D12): ALL_HANDLERS → each distinct staff (current lead LEAD, other leads PRIOR_LEAD, helpers HELPER); LEAD_ONLY → the current lead. */
    public static @NotNull List<Credit> credits(@NotNull List<HandlerRow> handlers, @NotNull UUID currentLead, @NotNull CreditMode mode);
    public record HandlerRow(@NotNull UUID staff, @NotNull String role) {}
    public record Credit(@NotNull UUID staff, @NotNull String role) {}
}
public final class PointsLedger {
    public PointsLedger(@NotNull AtomicReference<ShopSettings> shop, @NotNull Clock clock)
    /** In the caller's transaction: adds points and a ledger row for each staff member; does nothing when the shop is off. @return points per staff */
    public @NotNull Map<UUID, Long> earn(@NotNull SqlSessionWrapper session, @NotNull Collection<UUID> staff, @NotNull String kind, long ticketId);
}
// TicketTransitions:
public @NotNull CloseResult close(long ticketId, @NotNull UUID lead);
public sealed interface CloseResult { record Closed(@NotNull Ticket ticket, @NotNull List<CreditPolicy.Credit> credits, @NotNull Map<UUID, Long> pointsEarned) implements CloseResult {}
    record NotLeading() implements CloseResult {} record NotInProgress(@NotNull TicketStage stage) implements CloseResult {} }
```

**What `close` does, in one transaction:**
1. a conditional update from `IN_PROGRESS` to `AWAITING_FEEDBACK`;
2. read every handler row;
3. `closeAll` on the handler rows;
4. insert `TicketFeedback`;
5. insert one `TicketCredit` row for each credit;
6. `PointsLedger.earn(…, "EARN_CLOSE")`, with `points.close` per staff member;
7. commit.

The service then publishes `CLOSED`, followed by `RATING_REQUESTED`, plus one `POINTS_EARNED` per staff member who earned points.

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

        List<CreditPolicy.Credit> credits = CreditPolicy.credits(rows, lead, CreditMode.ALL_HANDLERS);

        Assertions.assertEquals(Set.of(new CreditPolicy.Credit(lead, "LEAD"), new CreditPolicy.Credit(helper, "HELPER"),
                new CreditPolicy.Credit(earlier, "PRIOR_LEAD")), Set.copyOf(credits));
    }

    @Test
    void leadOnlyCreditsJustTheCurrentLead() { … }
}
```

  - `TicketTransitionsCloseTest.closingMovesToAwaitingFeedbackWithOneCreditAndOnePoint`: open, claim, close. The stage is `AWAITING_FEEDBACK`, there's 1 credit, the balance is 1, there's a ledger row of kind `EARN_CLOSE`, and `StageAgreement` holds.
  - `TicketTransitionsCloseTest.closingWithTheShopOffEarnsNothing`.
  - Update the piece 1 transition tests that expected `FINISHED` after close.
- [ ] Run `./gradlew :paper:test --tests "*CreditPolicyTest" --tests "*TicketTransitions*"` and expect FAIL: the new close path doesn't exist yet.
- [ ] Implement it, and remove `closeUnrated` along with its piece 1 note in `CLAUDE.md`.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(ticket): close tickets into awaiting feedback and credit their handlers`.

---

## Task 4: Rating and dismissing

**Files**
- modify:
  - `TicketTransitions`, adding `rate`;
  - `TicketService`, adding `rate`;
  - `TicketEventType`, adding `RATED`, `DISMISSED` and `POINTS_EARNED`;
  - `api`, adding `TicketRatedEvent`, `TicketDismissedEvent`, `PointsEarnedEvent` and `Rating` (enum `UP`, `DOWN`).
- test: `TicketTransitionsRateTest`.

**Interfaces**

```java
public enum RatingChoice { UP, DOWN, DISMISS }
public sealed interface RateResult { record Rated(@NotNull Ticket ticket, @NotNull RatingChoice choice, @NotNull List<UUID> credited, @NotNull Map<UUID, Long> pointsEarned) implements RateResult {}
    record NothingToRate() implements RateResult {} }
public @NotNull RateResult rate(@NotNull UUID owner, @NotNull RatingChoice choice);   // the owner's awaiting-feedback ticket
```

**What `rate` does, in one transaction:**
1. find the owner's `AWAITING_FEEDBACK` ticket;
2. `finish`, with outcome `RATED_UP`, `RATED_DOWN` or `UNRATED`;
3. `TicketCreditMapper.rate`, with `UP`, `DOWN` or `NULL`;
4. on a thumbs up, `PointsLedger.earn(…, "EARN_RATING")`, with `points.thumbs-up` per credited staff member;
5. commit.

**Steps**

- [ ] Write the failing tests:
  - `aThumbsUpFinishesTheTicketAndGivesEveryCreditedStaffTwoPoints`: two credited staff, so each has a balance of 3 (1 from close plus 2), and the outcome is `RATED_UP`;
  - `aThumbsDownTakesNoPointsAway`: the balance stays 1;
  - `dismissingFinishesUnratedAndLeavesSatisfactionUnchanged`: `countsFor` gives up 0 and down 0;
  - `ratingTwiceIsNothingToRate`.
- [ ] Run `./gradlew :paper:test --tests "*TicketTransitionsRateTest"` and expect FAIL: `rate` doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(ticket): add rating and dismissal with thumbs-up points`.

---

## Task 5: The rating dialog, reminders and prompting on join

**Files**
- create:
  - `feedback/RatingPrompter.java`;
  - `dialog/RatingModel.java`, `RatingBuilder.java`;
  - `DialogRenderer.rating(...)`.
- modify:
  - `EventDelivery`: on `RATING_REQUESTED`, prompt the owner if they're local;
  - `ProfileListener`: prompt on join;
  - `TickersPlugin`: schedule the reminder.
- add these messages and keys:
  - `dialog.rating-title`: `<light_purple><b>How did we do?`;
  - `dialog.rating-body`: `<gray><white><staff></white> helped you with your ticket. Were you happy with the help?`;
  - `dialog.rating-up`: `<green><b>👍 Yes`;
  - `dialog.rating-down`: `<red><b>👎 No`;
  - `dialog.rating-dismiss`: `<gray>No feedback`;
  - `rate.thanks`: `<prefix> <green>Thanks for your feedback.`;
  - `rate.none`: `<prefix> <gray>You have no ticket waiting for feedback.`
- test: `RatingPrompterTest`, `RatingBuilderTest`.

**Interfaces**

```java
public final class RatingPrompter {
    public RatingPrompter(@NotNull MariaDatabase database, @NotNull AtomicReference<TicketSettings> settings, @NotNull Clock clock,
                          @NotNull Executor dbExecutor, @NotNull Executor mainThread, @NotNull Consumer<DuePrompt> show)
    /** Finds due prompts for these local players (lastPromptTime older than reminder-seconds, or never), touches them, shows them. */
    public @NotNull CompletableFuture<Integer> promptDue(@NotNull Collection<UUID> localPlayers);
    public record DuePrompt(@NotNull UUID owner, long ticketId, @NotNull List<UUID> staff) {}
}
```

**Steps**

- [ ] Write the failing tests:
  - `RatingPrompterTest.anOwnerPromptedLessThanTheIntervalAgoIsNotPromptedAgain`;
  - `RatingPrompterTest.anOwnerNeverPromptedIsPromptedAndTouched`;
  - `RatingBuilderTest.theDialogNamesEveryCreditedStaffMember`.
- [ ] Run `./gradlew :paper:test --tests "*Rating*"` and expect FAIL: the classes don't exist.
- [ ] Implement them. The reminder runs every `review.reminder-seconds × 20` ticks, using `runTaskTimer`. It reads local players on the main thread, then passes the work to `promptDue`.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(feedback): ask owners to rate, with reminders and a prompt on join`.

---

## Task 6: Stats, leaderboard, history and reset

**Files**
- create: `stats/StatsService.java`, `stats/StaffStats.java`, `stats/HistoryPage.java`, `stats/HistoryEntry.java`.
- modify:
  - `TicketService.stats`: satisfaction is now `up / (up + down)` over `RATED_*` resolutions;
  - `TicketResolutionMapper`: add `countByOutcome(String)` and `selectFinishedPage(offset, limit)`.
- test: `StatsServiceTest` (database).

**Interfaces**

```java
public record StaffStats(@NotNull UUID staff, int up, int down) { public int total(); public @NotNull OptionalInt satisfactionPercent(); }
public record HistoryEntry(@NotNull Ticket ticket, @NotNull TicketOutcome outcome, @NotNull Instant finishedTime,
                           @NotNull List<UUID> handlers, @NotNull Optional<String> rejectReason) {}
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
  - `theLeaderboardOrdersByThumbsUpThenSatisfaction`;
  - `aResetZeroesStatsButKeepsHistoryAndPoints`: after the reset, stats are 0 and 0, history still lists the tickets, and the balance is unchanged (R7.16);
  - `serverStatsSatisfactionIgnoresDismissedTickets`;
  - `satisfactionIsEmptyWithNoRatings`.
- [ ] Run `./gradlew :paper:test --tests "*StatsServiceTest"` and expect FAIL: `StatsService` doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(stats): add staff stats, leaderboard, history and reset`.

---

## Task 7: The points service and the shop dialog

**Files**
- create:
  - `shop/PointsService.java`;
  - `shop/PurchaseResult.java`, `AdjustResult.java`;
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
    /** Conditional debit + PURCHASE ledger row in one transaction (D14); the caller runs the reward's commands on the main thread on Bought. */
    public @NotNull CompletableFuture<PurchaseResult> purchase(@NotNull UUID staff, @NotNull String rewardId);
    public @NotNull CompletableFuture<AdjustResult> adjust(@NotNull UUID staff, long delta, @NotNull Optional<UUID> by, @NotNull String note);
    public @NotNull CompletableFuture<List<LedgerLine>> log(@NotNull UUID staff, int page);
    public @NotNull CompletableFuture<List<LedgerLine>> purchases(int page);
}
```

**How the dialogs work:**
- **The shop** lists each reward with its name, colour, tooltip and cost, filtered by the reward's permission. A reward the staff member can't afford shows its cost in red, and stays clickable so they're told how many more points they need.
- **Clicking a reward** opens the confirmation (R7.13), which shows the cost and the balance afterwards, with **Buy** and **Cancel**.
- **After a purchase,** `ShopDialogs` runs each command with `Bukkit.dispatchCommand(console, command.replace("<player>", name).replace("<uuid>", uuid))` on the main thread.

**Steps**

- [ ] Write the failing tests:
  - `PointsServiceTest.concurrentPurchasesNeverOverspend`: a balance of 10, and five threads each buying a reward that costs 3. Exactly 3 purchases succeed, and the balance ends at 1.
  - `PointsServiceTest.anAdjustmentBelowZeroIsRefusedAndRecordsNothing`.
  - `PointsServiceTest.everyPurchaseAndAdjustmentWritesALedgerRow`.
  - `ShopBuilderTest.aRewardTheStaffMemberCannotAffordIsMarked`.
  - `ShopBuilderTest.aRewardBehindAPermissionIsHidden`.
- [ ] Run `./gradlew :paper:test --tests "*PointsServiceTest" --tests "*ShopBuilderTest"` and expect FAIL: the classes don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(shop): add points, purchases, adjustments and the shop dialog`.

---

## Task 8: Commands, permissions and messages for piece 2

**Files**
- modify:
  - `TicketCommand`, adding `hpstats [name]`, `hptop [count]`, `history [page]`, `hpreset <name> [confirm]`, `shop`, `points [name]`, `points log [name]`, `points add <name> <n> <reason…>`, `points remove <name> <n> <reason…>` and `rate up|down|dismiss`;
  - `Permissions` and `paper-plugin.yml`, with the spec §6 piece 2 rows;
  - `TicketReplies`;
  - `messages.yml` and `MessageKeys`.
- test: extend `TicketRepliesTest` and `PermissionsDeclaredTest`.

**How the commands behave:**
- **Hidden with the shop off:** `shop` and `points …` aren't registered in the command tree when `shop.yml` has `enabled: false`. The plugin re-registers commands on reload with `LifecycleEvents.COMMANDS` (Paper rebuilds the tree), so switching the shop on or off takes effect at reload.
- **`rate`:** what the rating dialog's buttons run. It's also usable by hand.
- **`hpreset` in game:** without `confirm`, it opens a confirmation dialog.
- **`hpreset` on the console:** it needs `confirm`.

**Messages to add** (with keys): the `hpstats.*` lines, the `hptop.*` header, rows and empty case, the `history.*` header, rows and empty case, `hpreset.confirm`, `hpreset.done` and `hpreset.unknown`, `shop.*`, and `points.*`:
- balance, earned (R7.10): `<prefix> <green>+<points> points</green> <gray>(<white><balance></white> total)`;
- not-enough: `<prefix> <red>You need <white><needed></white> more points.`;
- bought, adjusted, would-go-negative;
- the log rows.

Each exhaustive switch gets one key per case.

**Steps**

- [ ] Write the failing tests: one reply test per new result case, and the permission declarations.
- [ ] Run `./gradlew :paper:test --tests "*TicketRepliesTest" --tests "*PermissionsDeclaredTest" --tests "*MessageKeysTest"` and expect FAIL: the replies, keys and permissions don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(command): add stats, history, reset, shop and points commands`.

---

## Task 9: Delivery for ratings and points

**Files**
- modify `EventDelivery`:
  - **`RATED`:** tell each credited handler who's online on this server, `alert.rated-up` or `alert.rated-down`.
  - **`POINTS_EARNED`:** tell the staff member, `points.earned`.
  - **`DISMISSED`:** nothing to deliver; only the `api` event fires.
- add the messages `alert.rated-up` (`<prefix> <gold><owner></gold> <green>liked</green> your help. <white>[+1]`) and `alert.rated-down` (`<prefix> <gold><owner></gold> <red>did not like</red> your help.`).
- test: extend `EventDeliveryTest`.

**Steps**

- [ ] Write the failing tests:
  - `aThumbsUpTellsEveryLocalCreditedHandler`;
  - `pointsEarnedGoesOnlyToThatStaffMember`.
- [ ] Run `./gradlew :paper:test --tests "*EventDeliveryTest"` and expect FAIL: these events aren't handled yet.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(player): deliver rating and points alerts`.

---

## Task 10: Live verification (manual) and CLAUDE.md

**Checks** on the piece 1 two-server setup. These can't run unattended: record each one as "not verified" in the commit message until someone has done it.
- [ ] Close a ticket on `lobby` while the owner is on `survival`. The rating dialog opens on `survival`.
- [ ] Ignore the rating dialog. It comes back after 60 seconds, after a server switch, and after a restart.
- [ ] A thumbs up tells the handler, shows `+2 points`, and `/ticket points` reads 3.
- [ ] **Dismiss** finishes the ticket, and `/ticket stats` satisfaction doesn't change.
- [ ] `/ticket shop`:
  - buying the cookie reward gives 16 cookies;
  - buying with too few points says how many more are needed;
  - setting `enabled: false` and reloading removes `/ticket shop` and `/ticket points`.
- [ ] `/ticket hpreset <name>` asks for confirmation. Afterwards, `hpstats` shows 0, while `history` and `points` are unchanged.

**Then:**
- [ ] Update `CLAUDE.md` with the feedback flow, credits (D12), points (D14) and the shop on/off switch.
- [ ] Run `./gradlew build`.
- [ ] Commit: `docs: record piece 2 in CLAUDE.md`, listing each manual check as verified or not verified.

## Requirement coverage (piece 2)

| Requirement | Task |
|---|---|
| R6.1–R6.3 | 3, 4, 5 |
| R6.4 | 9 |
| R6.7 | 3, 4, 6 |
| R7.1–R7.5 | 6, 8 |
| R7.7 | 3 |
| R7.8–R7.16 | 2, 3, 4, 7, 8, 9 |
| R3.4 (satisfaction) | 6 |
