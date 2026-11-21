# Tickets — Piece 5 (Integrations) Implementation Plan

**Goal:** the optional integrations, each one a feature module the host loads at runtime:
- player-notifications;
- Discord webhooks;
- PlaceholderAPI;
- CarbonChat ticket chat with transcripts;
- packet fireworks;
- Namebook.

The host gains the transcript table and screens, plus the `TicketsApi` service. The one-off importer for old data is built as well, but never committed.

**Spec:** D15, D16, §2 (modules), §4 V5, §5.6, §11, §6 piece 5 row.
**Builds on:** pieces 1–4. The piece 1 conventions apply, plus the `modules` skill for every module.

**Dependencies** (versions from your other projects; add them to `gradle/libs.versions.toml`):

| Library | Coordinates | Version | Repository |
|---|---|---|---|
| player-notifications API | `io.github.md5sha256:player-notifications-api` | 1.5.0 | `https://maven.minecraftcitiesnetwork.com/releases` |
| Namebook API | `com.minecraftcitiesnetwork:namebook-api` | 1.0.1-SNAPSHOT | the snapshots repository |
| CarbonChat API | `de.hexaoxi:carbonchat-api` | 3.0.0-beta.39 | Maven Central |
| PlaceholderAPI | `me.clip:placeholderapi` | 2.12.3 | `https://repo.extendedclip.com/content/repositories/placeholderapi/` |
| packetevents | `com.github.retrooper:packetevents-spigot` | 2.14.0 | `https://repo.codemc.io/repository/maven-releases/` |

All of these are `compileOnly` in their module. None of them is shaded: each plugin provides its own classes at runtime.

---

## Task 1: Module build convention, `TicketsApi` and the module manager

**Files**
- create:
  - `buildSrc/src/main/kotlin/tickers-module.gradle.kts` (the modules skill's `paper-adapter` convention, renamed);
  - `api/src/main/java/…/api/TicketsApi.java`, `TranscriptWriter.java`, `NameResolverApi.java`, `ProfileView.java`;
  - `paper/src/main/java/…/tickers/TicketsApiImpl.java`.
- modify:
  - `settings.gradle.kts` (`include("modules:…")`, per module, as each task adds it);
  - `paper/build.gradle.kts`: a `moduleJars` configuration, and a `Sync` task `installModules` into `run/plugins/Tickers/modules/`, wired before `runServer`;
  - `TickersPlugin`: register `TicketsApi` with the `ServicesManager`, and make sure the module manager starts last;
  - `paper-plugin.yml`: dependencies on PlaceholderAPI, CarbonChat, packetevents, PlayerNotifications and Namebook, each `required: false`, `join-classpath: true` and `load: BEFORE`.
- test:
  - `paper/src/test/java/…/tickers/TicketsApiImplTest.java`;
  - `buildSrc`-free `ModuleManifestTest` helper in `api/src/testFixtures`. Each module reuses it to check its own manifest.

**Interfaces**

```java
public interface TicketsApi {
    @NotNull CompletableFuture<Optional<Ticket>> ticket(long id);
    @NotNull CompletableFuture<List<Ticket>> openTicketsOf(@NotNull UUID player);
    /** Members of the player's active ticket: owner, lead, helpers. Empty when they are on none. */
    @NotNull CompletableFuture<Optional<TicketMembers>> membersOf(@NotNull UUID player);
    @NotNull CompletableFuture<Optional<ProfileView>> profile(@NotNull UUID player);
    @NotNull CompletableFuture<List<ProfileView>> offlineStaffLastOn(@NotNull String serverId, @NotNull Optional<String> tier);
    @NotNull Optional<String> serverOf(@NotNull UUID player);          // presence
    @NotNull String serverId();
    @NotNull TranscriptWriter transcriptWriter();
    @NotNull NameResolverApi names();
    /** Replaces the name resolver (spec D16); returns the previous one so shutdown can restore it. */
    @NotNull NameResolverApi replaceNames(@NotNull NameResolverApi resolver);
    @NotNull CompletableFuture<StatsSnapshot> stats();                  // counts, per-staff stats, leaderboard, balances (placeholders)
}
public record TicketMembers(long ticketId, @NotNull UUID owner, @NotNull UUID lead, @NotNull Set<UUID> helpers) {}
public record ProfileView(@NotNull UUID uuid, @NotNull String name, @NotNull String lastServer, boolean staff, @NotNull Optional<String> tier) {}
public interface TranscriptWriter { void write(long ticketId, @NotNull UUID sender, @NotNull String plainText, @NotNull Instant sentTime); }  // async, fire-and-forget, logged on failure
public interface NameResolverApi {                                      // the api mirror of NameResolver (Task 8 of piece 1)
    @NotNull CompletableFuture<Optional<UUID>> uuidOf(@NotNull String name);
    @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players);
}
```

The host's `NameResolver` implements `NameResolverApi`. A module's replacement is wrapped, so that an empty answer or a failure falls back to the host's own resolver (spec D16).

**Steps**

- [ ] Write the failing tests:
  - `TicketsApiImplTest.membersOfReturnsTheOwnerLeadAndHelpersOfAnActiveTicket`;
  - `TicketsApiImplTest.aReplacedResolverFallsBackToProfilesWhenItReturnsEmpty`;
  - `TicketsApiImplTest.offlineStaffLastOnFiltersByServerAndTier`.
- [ ] Run `./gradlew :paper:test --tests "*TicketsApiImplTest"` and expect FAIL: `TicketsApiImpl` doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(api): add the TicketsApi service and the module build convention`.

---

## Task 2: Transcripts in the host (V5)

**Files**
- create:
  - `V5__ticket_chat.sql` (spec §4 V5, verbatim), and step 5 in `TickersSchemaMigrator.MIGRATIONS`;
  - `TranscriptLineMapper` and `ChatReturnMapper` pairs;
  - `transcript/TranscriptService.java`;
  - `dialog/TranscriptBuilder.java`.
- modify:
  - `TicketCommand`: add `transcript <ticketId> [page]`, with the `tickers.command.transcript` permission;
  - the history dialog: each entry gets a **Transcript** button;
  - `messages.yml` and `MessageKeys`: add `transcript.header`, `transcript.line`, `transcript.empty` and `transcript.notice`. The last is R17.8's "this chat is saved and staff can read it".
- test: `TranscriptServiceTest` (database), `TranscriptBuilderTest`.

**Steps**

- [ ] Write the failing tests:
  - `linesComeBackInTheOrderTheyWereWritten`;
  - `aTranscriptLineIsPlainTextEvenIfItLooksLikeMiniMessage`: the text `<click:run_command:/op me>hi` is shown literally;
  - `TranscriptBuilderTest.namesAreLookedUpNotStored`.
- [ ] Run `./gradlew :paper:test --tests "*Transcript*"` and expect FAIL: the classes don't exist.
- [ ] Implement them.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(transcript): store and show ticket chat transcripts`.

---

## Task 3: The `namebook` module

**Files**
- create the `modules/namebook/` module:
  - `build.gradle.kts`: `id("tickers-module")` and `compileOnly(libs.namebook.api)`;
  - `module-manifest.yml`: `module-name: namebook`, `entry-class: com.minecraftcitiesnetwork.tickers.namebook.NamebookModule`, `expected-plugin-class: com.minecraftcitiesnetwork.tickers.TickersPlugin`, `reloadable: false`, `author: Technofied`;
  - `NamebookModule.java`, the entry, with no Namebook types;
  - `NamebookBinding.java`, the only class that imports `com.minecraftcitiesnetwork.namebook.api`.
- test: `NamebookResolverTest`, with a fake `Namebook`; `ManifestTest`.

**Steps**

- [ ] Write the failing tests:
  - `aNameNamebookKnowsIsResolvedThroughIt`;
  - `aNamebookFailureFallsBackToTheHostResolver`;
  - `shutdownRestoresThePreviousResolver`;
  - `ManifestTest.theManifestUsesKebabCaseKeysAndTheHostClass`.
- [ ] Run `./gradlew :modules:namebook:test` and expect FAIL: the module doesn't exist.
- [ ] Implement it:
  - **Initialise:** if `isPluginEnabled("Namebook")` and `NamebookFinder.find(services)` finds the service, call `api.replaceNames(binding)` and keep the previous resolver.
  - **Shut down:** restore the previous resolver.
  - **Guard:** `LinkageError`, as in the modules skill.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`. Then check the module's shadow jar with `javap -v` (modules skill): its superclass must be the relocated `SimplePluginModule`.
- [ ] Commit: `feat(namebook): resolve names through Namebook when it is installed`.

---

## Task 4: The `placeholders` module

**Files**
- create the `modules/placeholders/` module:
  - `PlaceholdersModule.java`;
  - `TickersExpansion.java`, the binding, which `extends PlaceholderExpansion`;
  - `PlaceholderCache.java`, which is pure and refreshed asynchronously;
  - `config.yml`, with `refresh-seconds: 30`;
  - the manifest, with `reloadable: true`.
- test: `PlaceholderCacheTest`.

**The placeholders** (identifier `tickers`):
- **Queue counts:** `%tickers_waiting%`, `%tickers_in_progress%`, `%tickers_awaiting%`, `%tickers_finished_today%` and `%tickers_satisfaction%`.
- **The viewing player's stats:** `%tickers_my_up%`, `%tickers_my_down%`, `%tickers_my_total%`, `%tickers_my_satisfaction%` and `%tickers_my_points%`.
- **The leaderboard:** `%tickers_top_<n>_name%` and `%tickers_top_<n>_up%`.

When the shop is off, `points` placeholders return `""`.

**Steps**

- [ ] Write the failing tests:
  - `aPlaceholderNeverQueriesTheDatabase`: the cache's lookup never calls the fake API;
  - `anUnknownRankIsEmpty`;
  - `pointsAreEmptyWhenTheShopIsOff`.
- [ ] Run `./gradlew :modules:placeholders:test` and expect FAIL: the module doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(placeholders): add PlaceholderAPI placeholders`.

---

## Task 5: The `webhooks` module

**Files**
- create the `modules/webhooks/` module:
  - `WebhooksModule.java`;
  - `WebhookSettings.java`, hand-read;
  - `TemplateRenderer.java`, pure, with JSON escaping;
  - `WebhookSender.java`, using `HttpClient` on its own single-thread executor, which shuts down when the module does;
  - `EventListener.java`;
  - `config.yml`;
  - the manifest, with `reloadable: true`.
- test: `TemplateRendererTest`, `WebhookSenderTest` (a local `com.sun.net.httpserver.HttpServer`), `WebhookSettingsTest`.

**`config.yml`:** `webhooks: {staff-log: {url: "", events: [opened, claimed, transferred, closed, rating-requested, rated, dropped, rejected, escalated]}}`, plus one template per event, in Discord JSON with `<placeholders>`.
- An empty `url` means the webhook is off.
- Names are resolved through `TicketsApi.names()` before rendering.

**How sending works:**
- Only events with `isLocalOrigin()` are posted.
- **Retries:** an HTTP 429 is retried after its `retry_after`. A `5xx` or I/O failure is retried up to 3 times, at 1, 2 and 4 seconds, then logged as a WARNING and dropped.

**Steps**

- [ ] Write the failing tests:
  - `aDescriptionWithQuotesAndNewlinesIsEscapedIntoValidJson`: the rendered output parses with Gson;
  - `onlyLocallyOriginatedEventsArePosted`;
  - `a429IsRetriedAfterItsRetryAfter`: a fake server returns 429 with `retry_after: 0.1` once, then 204, so the server sees 2 requests;
  - `anEmptyUrlSendsNothing`.
- [ ] Run `./gradlew :modules:webhooks:test` and expect FAIL: the module doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(webhooks): post ticket events to Discord webhooks`.

---

## Task 6: The `notifications` module

**Files**
- create the `modules/notifications/` module:
  - `NotificationsModule.java`;
  - `PnBinding.java`, the only class that imports player-notifications types;
  - `RecipientRouter.java`, which is pure;
  - `TicketNotificationRenderer.java`;
  - `DefaultsSnippetWriter.java`;
  - `config.yml`, with the expiry for new-ticket alerts (default 3600 seconds);
  - the manifest, with `reloadable: true`.
- test: `RecipientRouterTest`, `DefaultsSnippetWriterTest`, `PnBindingTest` (with a fake `NotificationService`).

**Registering categories (spec §5.6):**
- **Registered:** the categories are `tickers-new`, `tickers-claimed`, `tickers-hold`, `tickers-feedback`, `tickers-rated`, `tickers-ended` and `tickers-escalation`. Each claims one data type with the same name.
- **Rendering:** each data type is registered with `registerJsonRenderable`, and renders a title and body from the module's messages.

**Who receives what:**
- **Routing:** `RecipientRouter.route(event, thisServerId, present, profiles)` gives the recipients this server must send to. They are recipients present here, plus offline recipients whose `lastServer` is this server.
- **New-ticket and escalation alerts:**
  - new-ticket alerts go to every staff member who is present here or last on here;
  - escalation alerts go only to staff of the escalated tier;
  - both are found with `TicketsApi.offlineStaffLastOn` plus presence.

**How notifications are sent:**
- **Sending:** `enqueueAndDeliver(notification, false)` with a player list (R2.10, R14.10).
- **New-ticket alerts expire (R14.8):** they use the key `tickers:new:<ticketId>` and expire after `config.yml`'s expiry. On `CLAIMED`, `REJECTED`, `CANCELLED` and `REMOVED`, every server calls `clearNotification("tickers:new:<id>")`.
- **The defaults snippet (spec §5.6, R14.5):** `DefaultsSnippetWriter` writes `defaults/delivery-defaults.yml` in the module folder on every start.

**Steps**

- [ ] Write the failing tests:

```java
class RecipientRouterTest {

    @Test
    void anOfflineStaffMemberIsNotifiedOnlyByTheirLastServer() {
        UUID staff = UUID.randomUUID();
        ProfileView profile = new ProfileView(staff, "Mod", "survival", true, Optional.empty());

        Set<UUID> fromLobby = RecipientRouter.staffRecipients("lobby", Map.of(), List.of(profile));
        Set<UUID> fromSurvival = RecipientRouter.staffRecipients("survival", Map.of(), List.of(profile));

        Assertions.assertTrue(fromLobby.isEmpty());
        Assertions.assertEquals(Set.of(staff), fromSurvival);
    }

    @Test
    void aPresentStaffMemberIsNotifiedOnlyByTheServerTheyAreOn() { … }
}
```

  - `PnBindingTest.aClaimClearsTheNewTicketNotification`;
  - `PnBindingTest.categoriesAreRegisteredOnStartAndUnclaimedOnShutdown`;
  - `DefaultsSnippetWriterTest.theSnippetListsChatAndDiscordForNewTicketsAndEscalations`.
- [ ] Run `./gradlew :modules:notifications:test` and expect FAIL: the module doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(notifications): send ticket notifications through player-notifications`.

---

## Task 7: The `chat` module (CarbonChat)

**Files**
- create the `modules/chat/` module:
  - `ChatModule.java`;
  - `CarbonBinding.java`, the only class that imports `net.draycia.carbon.api`;
  - `TicketChannel.java`, the binding's `ChatChannel` implementation;
  - `MembershipCache.java`, which is pure;
  - `ChatSwitcher.java`;
  - `config.yml`, with `quick-prefix: "#"` and `command-name: "tc"`;
  - the manifest, with `reloadable: true`.
- test: `MembershipCacheTest`, `ChatSwitcherTest` (with fakes).

**How it works (spec §5.6 `chat`):**
- **One channel:** a single channel, `tickers:ticket`, with `shouldCrossServer() = true` and `radius() = -1`. Its permissions come from `channelRegistry().channelPermissions("tickers.chat")`.
- **Recipients:** `recipients(sender)` returns the online members of the sender's active ticket, from `MembershipCache`. The cache is seeded on start from `TicketsApi.membersOf`, for every online player, and kept up to date by the claim, transfer, helper, close, drop, requeue and remove events.
- **Switching in and out (R17.3):** `ChatSwitcher` saves the player's current channel into `ChatReturn` through the host API, switches them into the ticket channel when they become a member, and restores the saved channel afterwards.
- **Telling members (R17.5, R17.8):**
  - joining and leaving the chat is announced to the members;
  - the owner gets `transcript.notice` when ticket chat starts.
- **Transcripts:** a listener on `CarbonChatEvent`, subscribed with the highest order number so it runs last, and skipping cancelled events. When the channel is the ticket channel and the sender is local, it writes the plain-text message through `TranscriptWriter`.

**Steps**

- [ ] Write the failing tests:
  - `membersAreTheOwnerLeadAndHelpers`;
  - `aClosedTicketRemovesEveryMember`;
  - `aMemberIsSwitchedInAndRestoredToTheirPreviousChannel`;
  - `onlyMessagesFromLocalSendersAreWrittenToTheTranscript`.
- [ ] Run `./gradlew :modules:chat:test` and expect FAIL: the module doesn't exist.
- [ ] Implement it. Add `ChatReturn` access to `TicketsApi` (`chatReturn()`), with save, take and delete, in the same commit.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(chat): add private ticket chat and transcripts through CarbonChat`.

---

## Task 8: The `fireworks` module (packetevents)

**Files**
- create the `modules/fireworks/` module:
  - `FireworksModule.java`;
  - `PacketFireworks.java`, the binding;
  - `FireworkSettings.java`;
  - `config.yml`, with colours `[LIME]`, fade `[WHITE]`, shape `CREEPER`, `trail: true`, `flicker: false`, `flight-ticks: 20` and `view-distance: 32`;
  - the manifest, with `reloadable: true`.
- test: `FireworkSettingsTest`.

**How it works:**
- **When:** on `TicketRatedEvent` with `UP`, for each credited handler who is online on this server.
- **What players see:** the binding sends `WrapperPlayServerSpawnEntity` for a firework rocket with the configured explosion metadata, to every player within `view-distance`. After `flight-ticks` it sends `WrapperPlayServerEntityStatus` (status 17, the explosion), then `WrapperPlayServerDestroyEntities`.
- **Visual only:** nothing is spawned on the server, so the firework can't cause damage or knockback (R6.6).
- **Entity ids:** they come from a counter starting at `Integer.MAX_VALUE / 2`, decreasing, to avoid clashing with real entities.

**Steps**

- [ ] Write the failing tests:
  - `theBundledConfigParses`;
  - `anUnknownShapeIsRejectedWithItsPath`.
- [ ] Run `./gradlew :modules:fireworks:test` and expect FAIL: the module doesn't exist.
- [ ] Implement it. The packets themselves can only be checked by hand, in Task 10.
- [ ] Run the same command and expect PASS.
- [ ] Run `./gradlew build`.
- [ ] Commit: `feat(fireworks): add visual-only packet fireworks for thumbs-up ratings`.

---

## Task 9: The importer for old data (local only, never committed)

**Files** (all under `importer/`, which git ignores)
- `importer/build.gradle.kts`: a standalone Gradle project using `application`, the MariaDB and SQLite drivers, and Gson.
- `importer/src/main/java/…/Importer.java`.
- `importer/README.md`.

**What it does (spec §11):**
- **Input:** the old plugin's `Honors` table, from MySQL or SQLite.
- **Name lookups:** names are mapped to UUIDs through the new `PlayerProfile` first, then through the Mojang API at `https://api.mojang.com/users/profiles/minecraft/<name>`, at most 1 request a second, with no player data sent beyond the name. Names that can't be resolved are skipped and logged.
- **Output:** for each record, a `FINISHED` `Ticket` with type `help` and category `imported`, plus its `TicketResolution`, a closed lead `TicketHandler` row and a `TicketCredit` row.
- **Profiles:** a `PlayerProfile` row for each resolved player, with `lastServer` set to `imported` and `isStaff` false.
- **Safety:** `--dry-run` prints counts only.
- **No shop points** are written.

**Steps**

- [ ] Write the failing test: `ImporterTest`, against a fixture `Honors` table in SQLite and Testcontainers MariaDB. Three rows, one with an unknown name, so 2 tickets are imported and 1 is skipped.
- [ ] Run `cd importer && ./gradlew test` and expect FAIL: the importer doesn't exist.
- [ ] Implement it.
- [ ] Run the same command and expect PASS.
- [ ] Don't commit. Check with `git status` that `importer/` doesn't appear.

---

## Task 10: Live verification (manual), CLAUDE.md and final checks

**Setup:** install PlaceholderAPI, CarbonChat (with Redis messaging on), packetevents, player-notifications 1.5 or later (with its Discord adapter) and Namebook on both test servers. Run `./gradlew :paper:installModules`.

**Checks** (record each as "not verified" until someone has done it):
- [ ] **Modules load:** every module logs that it loaded. Removing any one optional plugin makes its module log one INFO line, and the host keeps working.
- [ ] **Ticket chat:**
  - after a claim, the owner and handler are switched into ticket chat;
  - `#hello` sends one message;
  - ticket chat works with the owner and handler on different servers;
  - after the ticket closes, both are back in their previous channel;
  - `/ticket transcript <id>` shows every line exactly once, which is the "Checks to run early" item in `REQUIREMENTS.md`.
- [ ] **Notifications:**
  - a staff member who is offline, with a linked Discord account, gets a DM for a new ticket straight away;
  - a staff member who is in game and has chosen Discord DMs also gets one (R14.10);
  - the new-ticket notification is gone from their inbox after it's claimed.
- [ ] **Webhooks:** with a real webhook URL, every listed event posts once, even with two servers running.
- [ ] **Placeholders:** `/papi parse me %tickers_waiting%` matches `/ticket stats`.
- [ ] **Fireworks:** a thumbs up shows a green creeper firework that does no damage when exploded next to a player.
- [ ] **Namebook:** with Namebook installed, reporting a Bedrock player by their prefixed name works, and so does reporting a player who joined before Tickers was installed.

**Then:**
- [ ] Update `CLAUDE.md`. Add a modules section for each module, saying what it needs and its config. Include the notifications module's defaults snippet and how to merge it into player-notifications' `delivery-defaults.yml`.
- [ ] Run `./gradlew build`.
- [ ] Commit: `docs: record piece 5 in CLAUDE.md`, listing each manual check as verified or not verified.

## Requirement coverage (piece 5)

| Requirement | Task |
|---|---|
| R2.10, R14.1, R14.2, R14.5–R14.10, R13.4 (notifications) | 1, 6 |
| R14.3, R14.4 | 5 |
| R7.6, R7.17 | 4 |
| R17.1–R17.8 | 2, 7 |
| R6.5, R6.6 | 8 |
| R12.6 | 3 |
| Importer (spec §11) | 9 |
