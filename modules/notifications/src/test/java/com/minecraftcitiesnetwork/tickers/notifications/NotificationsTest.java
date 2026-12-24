package com.minecraftcitiesnetwork.tickers.notifications;

import com.minecraftcitiesnetwork.tickers.Await;
import com.minecraftcitiesnetwork.tickers.ModuleManifests;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.api.ProfileView;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketDroppedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalatedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalationUnavailableEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHeldEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketOpenedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRejectedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRemovedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRequeuedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketTransferredEvent;
import io.github.md5sha256.playernotifications.api.NotificationDataTypeRegistry;
import io.github.md5sha256.playernotifications.api.NotificationService;
import io.github.md5sha256.playernotifications.api.TypedNotification;
import io.github.md5sha256.playernotifications.api.category.NotificationCategoryRegistry;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class NotificationsTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    /** What was asked of the notification system. */
    private record Sent(@NotNull NoticeKind kind, @NotNull String key, @NotNull Optional<Instant> expiry,
                        @NotNull TicketNotice notice, @NotNull Set<UUID> recipients) {
    }

    private static final class FakePort implements NotificationPort {

        private final List<Sent> sent = new CopyOnWriteArrayList<>();
        /** Put in the inbox without being pushed. */
        private final List<Sent> kept = new CopyOnWriteArrayList<>();
        private final List<String> cleared = new CopyOnWriteArrayList<>();
        /** Sends and clears in the order they were asked for. */
        private final List<String> asked = new CopyOnWriteArrayList<>();
        /** Done when a notification has been stored; a test replaces it to keep one in the air. */
        private CompletableFuture<Void> stored = CompletableFuture.completedFuture(null);

        @Override
        public @NotNull CompletableFuture<Void> send(@NotNull NoticeKind kind, @NotNull String key,
                                                     @NotNull Optional<Instant> expiry, @NotNull TicketNotice notice,
                                                     @NotNull Set<UUID> recipients) {
            this.sent.add(new Sent(kind, key, expiry, notice, recipients));
            this.asked.add("send " + key);
            return this.stored;
        }

        @Override
        public void keep(@NotNull NoticeKind kind, @NotNull String key, @NotNull TicketNotice notice,
                         @NotNull Set<UUID> recipients) {
            this.kept.add(new Sent(kind, key, Optional.empty(), notice, recipients));
        }

        @Override
        public void clear(@NotNull String key) {
            this.cleared.add(key);
            this.asked.add("clear " + key);
        }
    }

    /** The network as one server sees it. */
    private static final class FakeDirectory implements Directory {

        private final String serverId;
        private final Set<UUID> staffHere = new HashSet<>();
        private final List<ProfileView> offlineStaff = new ArrayList<>();
        private final Map<UUID, String> online = new HashMap<>();
        private final Map<UUID, ProfileView> profiles = new HashMap<>();
        /** Done when the offline staff can be read; a test replaces it to keep a lookup waiting. */
        private CompletableFuture<Void> offlineLookup = CompletableFuture.completedFuture(null);

        FakeDirectory(@NotNull String serverId) {
            this.serverId = serverId;
        }

        @Override
        public @NotNull String serverId() {
            return this.serverId;
        }

        @Override
        public @NotNull Set<UUID> onlineStaffHere(@NotNull Optional<String> tier) {
            return Set.copyOf(this.staffHere);
        }

        @Override
        public @NotNull CompletableFuture<List<ProfileView>> offlineStaffLastHere(@NotNull Optional<String> tier) {
            return this.offlineLookup.thenApply(ready -> this.offlineStaff.stream()
                    .filter(profile -> tier.isEmpty() || tier.equals(profile.tier())).toList());
        }

        @Override
        public @NotNull CompletableFuture<Optional<String>> serverOf(@NotNull UUID player) {
            return CompletableFuture.completedFuture(Optional.ofNullable(this.online.get(player)));
        }

        @Override
        public @NotNull CompletableFuture<Optional<ProfileView>> profile(@NotNull UUID player) {
            return CompletableFuture.completedFuture(Optional.ofNullable(this.profiles.get(player)));
        }

        @Override
        public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
            Map<UUID, Optional<String>> names = new HashMap<>();
            players.forEach(player -> names.put(player, Optional.ofNullable(this.profiles.get(player))
                    .map(ProfileView::name)));
            return CompletableFuture.completedFuture(names);
        }
    }

    private final UUID owner = UUID.randomUUID();
    private final UUID staff = UUID.randomUUID();
    private final FakePort port = new FakePort();
    private final FakeDirectory lobby = new FakeDirectory("lobby");
    private final AtomicReference<NoticeTexts> texts = new AtomicReference<>(bundled());
    private final TicketNotifier notifier = new TicketNotifier(this.lobby, this.port, this.texts,
            Clock.fixed(NOW, ZoneOffset.UTC), Logger.getLogger("test"));

    private static @NotNull NoticeTexts bundled() {
        try (InputStream stream = NotificationsTest.class.getResourceAsStream("/config.yml")) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return NoticeTexts.read(YamlConfigurationLoader.builder().source(() -> reader).build().load());
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }

    private @NotNull Ticket ticket(@NotNull TicketStage stage, @NotNull Optional<UUID> lead) {
        return new Ticket(7, "help", "question", this.owner, "<red>where is spawn?", "lobby", NOW, stage, lead);
    }

    private static @NotNull String plain(@NotNull Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    // --- routing

    @Test
    void anOfflineStaffMemberIsNotifiedOnlyByTheirLastServer() {
        ProfileView profile = new ProfileView(this.staff, "Mod", "survival", true, Optional.empty());

        Assertions.assertTrue(RecipientRouter.staffRecipients("lobby", Set.of(), List.of(profile)).isEmpty());
        Assertions.assertEquals(Set.of(this.staff),
                RecipientRouter.staffRecipients("survival", Set.of(), List.of(profile)));
    }

    @Test
    void aPresentPersonIsNotifiedOnlyByTheServerTheyAreOnWhereverTheyWereLast() {
        Optional<ProfileView> lastOnLobby = Optional.of(new ProfileView(this.owner, "Steve", "lobby", false,
                Optional.empty()));

        Assertions.assertTrue(RecipientRouter.sendsTo("survival", Optional.of("survival"), lastOnLobby));
        Assertions.assertFalse(RecipientRouter.sendsTo("lobby", Optional.of("survival"), lastOnLobby));
        Assertions.assertTrue(RecipientRouter.sendsTo("lobby", Optional.empty(), lastOnLobby));
        Assertions.assertFalse(RecipientRouter.sendsTo("survival", Optional.empty(), lastOnLobby));
        // Someone who has never joined belongs to no server.
        Assertions.assertFalse(RecipientRouter.sendsTo("lobby", Optional.empty(), Optional.empty()));
    }

    // --- events

    @Test
    void aNewTicketGoesToStaffHereAndOfflineStaffLastHereButNotItsOwnerAndItExpires() {
        UUID offline = UUID.randomUUID();
        this.lobby.staffHere.addAll(Set.of(this.staff, this.owner));
        this.lobby.offlineStaff.add(new ProfileView(offline, "Away", "lobby", true, Optional.empty()));

        this.notifier.onOpened(new TicketOpenedEvent(ticket(TicketStage.WAITING, Optional.empty()),
                Optional.of(this.owner), true));

        Sent sent = this.port.sent.getFirst();
        Assertions.assertEquals(NoticeKind.NEW, sent.kind());
        Assertions.assertEquals("tickers:new:7", sent.key());
        Assertions.assertEquals(Optional.of(NOW.plusSeconds(3600)), sent.expiry());
        Assertions.assertEquals(Set.of(this.staff, offline), sent.recipients());
        Assertions.assertEquals("opened", sent.notice().text());
    }

    @Test
    void aNewTicketWithNobodyToTellSendsNothing() {
        this.notifier.onOpened(new TicketOpenedEvent(ticket(TicketStage.WAITING, Optional.empty()),
                Optional.of(this.owner), false));

        Assertions.assertTrue(this.port.sent.isEmpty());
    }

    @Test
    void aClaimWhileTheNewTicketNotificationIsStillBeingPreparedClearsItOnlyOnceItHasBeenSent() {
        this.lobby.staffHere.add(this.staff);
        this.lobby.offlineLookup = new CompletableFuture<>();
        UUID claimer = UUID.randomUUID();

        // Opened and claimed at once: the staff to notify are still being looked up.
        this.notifier.onOpened(new TicketOpenedEvent(ticket(TicketStage.WAITING, Optional.empty()),
                Optional.of(this.owner), true));
        this.notifier.onClaimed(new TicketClaimedEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(claimer)),
                Optional.of(claimer), true));
        Assertions.assertTrue(this.port.asked.isEmpty());

        this.lobby.offlineLookup.complete(null);

        // Cleared first, the notification would have been stored afterwards and stayed in every inbox.
        Assertions.assertEquals(List.of("send tickers:new:7", "clear tickers:new:7"), this.port.asked);
    }

    @Test
    void aClaimWhileTheNewTicketNotificationIsStillBeingStoredClearsItOnlyOnceItIs() {
        this.lobby.staffHere.add(this.staff);
        this.port.stored = new CompletableFuture<>();
        UUID claimer = UUID.randomUUID();

        this.notifier.onOpened(new TicketOpenedEvent(ticket(TicketStage.WAITING, Optional.empty()),
                Optional.of(this.owner), true));
        this.notifier.onClaimed(new TicketClaimedEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(claimer)),
                Optional.of(claimer), true));
        Assertions.assertEquals(List.of("send tickers:new:7"), this.port.asked);

        this.port.stored.complete(null);

        Assertions.assertEquals(List.of("send tickers:new:7", "clear tickers:new:7"), this.port.asked);
    }

    @Test
    void aNewTicketNotificationThatTakesTooLongIsLoggedAndClearedAgainOnceItIsStoredAfterAll() {
        RecordingLog log = new RecordingLog();
        TicketNotifier impatient = new TicketNotifier(this.lobby, this.port, this.texts,
                Clock.fixed(NOW, ZoneOffset.UTC), log.logger(), Duration.ofMillis(50));
        this.lobby.staffHere.add(this.staff);
        this.port.stored = new CompletableFuture<>();
        UUID claimer = UUID.randomUUID();

        impatient.onOpened(new TicketOpenedEvent(ticket(TicketStage.WAITING, Optional.empty()),
                Optional.of(this.owner), true));
        impatient.onClaimed(new TicketClaimedEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(claimer)),
                Optional.of(claimer), true));
        Assertions.assertTrue(Await.until(() -> !this.port.cleared.isEmpty()));

        // Not waited for any longer, and said so.
        Assertions.assertEquals(List.of("send tickers:new:7", "clear tickers:new:7"), this.port.asked);
        Assertions.assertEquals(List.of(Level.WARNING), log.levels());

        // Stored late, after the clear, it would stay in every inbox until it expired.
        this.port.stored.complete(null);
        Assertions.assertEquals(List.of("send tickers:new:7", "clear tickers:new:7", "clear tickers:new:7"),
                this.port.asked);
    }

    @Test
    void aClaimLongAfterASlowNotificationWasGivenUpOnStillWaitsForItToBeStored() {
        RecordingLog log = new RecordingLog();
        TicketNotifier impatient = new TicketNotifier(this.lobby, this.port, this.texts,
                Clock.fixed(NOW, ZoneOffset.UTC), log.logger(), Duration.ofMillis(50));
        this.lobby.staffHere.add(this.staff);
        this.port.stored = new CompletableFuture<>();
        UUID claimer = UUID.randomUUID();

        impatient.onOpened(new TicketOpenedEvent(ticket(TicketStage.WAITING, Optional.empty()),
                Optional.of(this.owner), true));
        Assertions.assertTrue(Await.until(() -> !log.records().isEmpty()));
        impatient.onClaimed(new TicketClaimedEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(claimer)),
                Optional.of(claimer), true));
        this.port.stored.complete(null);

        Assertions.assertEquals("clear tickers:new:7", this.port.asked.getLast());
        Assertions.assertEquals("send tickers:new:7", this.port.asked.getFirst());
    }

    @Test
    void aNotificationThatIsNeverStoredIsNotRememberedPastTheTimeItWouldHaveExpired() {
        // One second, where the bundled config gives it hours.
        AtomicReference<NoticeTexts> brief = new AtomicReference<>(new NoticeTexts(1, bundled().texts()));
        TicketNotifier patient = new TicketNotifier(this.lobby, this.port, brief, Clock.fixed(NOW, ZoneOffset.UTC),
                Logger.getLogger("test"));
        this.lobby.staffHere.add(this.staff);
        this.port.stored = new CompletableFuture<>();
        UUID claimer = UUID.randomUUID();

        patient.onOpened(new TicketOpenedEvent(ticket(TicketStage.WAITING, Optional.empty()),
                Optional.of(this.owner), true));
        Assertions.assertTrue(Await.until(() -> patient.beingSent() == 0));
        patient.onClaimed(new TicketClaimedEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(claimer)),
                Optional.of(claimer), true));

        // Nothing is waited for any more: stored now, the notification would be out of date at once.
        Assertions.assertEquals(List.of("send tickers:new:7", "clear tickers:new:7"), this.port.asked);
    }

    @Test
    void aClaimClearsTheNewTicketNotificationAndTellsAnOfflineOwnerFromTheirLastServerOnly() {
        FakeDirectory survival = new FakeDirectory("survival");
        FakePort survivalPort = new FakePort();
        TicketNotifier other = new TicketNotifier(survival, survivalPort, this.texts,
                Clock.fixed(NOW, ZoneOffset.UTC), Logger.getLogger("test"));
        ProfileView lastOnSurvival = new ProfileView(this.owner, "Steve", "survival", false, Optional.empty());
        this.lobby.profiles.put(this.owner, lastOnSurvival);
        survival.profiles.put(this.owner, lastOnSurvival);
        TicketClaimedEvent event = new TicketClaimedEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(this.staff)),
                Optional.of(this.staff), true);

        this.notifier.onClaimed(event);
        other.onClaimed(event);

        // Every server clears its own copy; only the server the owner was last on tells them.
        Assertions.assertEquals(List.of("tickers:new:7"), this.port.cleared);
        Assertions.assertEquals(List.of("tickers:new:7"), survivalPort.cleared);
        Assertions.assertTrue(this.port.sent.isEmpty());
        Assertions.assertEquals(Set.of(this.owner), survivalPort.sent.getFirst().recipients());
        Assertions.assertEquals(NoticeKind.CLAIMED, survivalPort.sent.getFirst().kind());
        Assertions.assertEquals(Optional.empty(), survivalPort.sent.getFirst().expiry());
    }

    @Test
    void aClosedTicketIsKeptForAnOwnerWhoIsOfflineAndWasLastHere() {
        this.lobby.profiles.put(this.owner, new ProfileView(this.owner, "Steve", "lobby", false, Optional.empty()));
        this.lobby.profiles.put(this.staff, new ProfileView(this.staff, "Mod", "lobby", true, Optional.empty()));

        this.notifier.onClosed(new TicketClosedEvent(ticket(TicketStage.FINISHED, Optional.empty()),
                Optional.of(this.staff), false, List.of(this.staff)));

        Sent sent = this.port.sent.getFirst();
        Assertions.assertEquals(NoticeKind.CLOSED, sent.kind());
        Assertions.assertEquals(Set.of(this.owner), sent.recipients());
        Assertions.assertEquals("Mod", sent.notice().values().get("staff"));
    }

    @Test
    void anOnlineOwnerIsNotPushedWhatTheLiveMessageAlreadyToldThem() {
        this.lobby.online.put(this.owner, "lobby");
        Ticket ticket = ticket(TicketStage.IN_PROGRESS, Optional.of(this.staff));
        Optional<UUID> actor = Optional.of(this.staff);

        this.notifier.onClaimed(new TicketClaimedEvent(ticket, actor, true));
        this.notifier.onTransferred(new TicketTransferredEvent(ticket, actor, true, this.staff, UUID.randomUUID()));
        this.notifier.onRequeued(new TicketRequeuedEvent(ticket, Optional.empty(), true, 1));

        Assertions.assertTrue(this.port.sent.isEmpty());
        // They stop mattering once read, so there is nothing to keep.
        Assertions.assertTrue(this.port.kept.isEmpty());
    }

    @Test
    void howATicketEndedIsKeptInTheInboxOfAnOnlineOwnerWithoutBeingPushed() {
        this.lobby.online.put(this.owner, "lobby");
        Ticket ticket = ticket(TicketStage.FINISHED, Optional.empty());
        Optional<UUID> actor = Optional.of(this.staff);

        this.notifier.onClosed(new TicketClosedEvent(ticket, actor, true, List.of(this.staff)));
        this.notifier.onDropped(new TicketDroppedEvent(ticket, actor, true));
        this.notifier.onRejected(new TicketRejectedEvent(ticket, actor, true, "spam"));
        this.notifier.onRemoved(new TicketRemovedEvent(ticket, actor, true));

        Assertions.assertTrue(this.port.sent.isEmpty());
        Assertions.assertEquals(List.of("closed", "dropped", "rejected", "removed"),
                this.port.kept.stream().map(kept -> kept.notice().text()).toList());
        Assertions.assertEquals(Set.of(this.owner), this.port.kept.getFirst().recipients());
    }

    @Test
    void onlyWhoeverIsAwayIsNotifiedOfAHoldBecauseTheOtherWasToldLive() {
        this.lobby.online.put(this.staff, "lobby");
        this.lobby.profiles.put(this.owner, new ProfileView(this.owner, "Steve", "lobby", false, Optional.empty()));

        this.notifier.onHeld(new TicketHeldEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(this.staff)),
                Optional.empty(), true, false, NOW.plusSeconds(300)));

        Assertions.assertEquals(1, this.port.sent.size());
        Assertions.assertEquals(Set.of(this.owner), this.port.sent.getFirst().recipients());
    }

    @Test
    void whoeverATicketIsEscalatedToIsNotPushedItBecauseTheyWereToldLive() {
        UUID senior = UUID.randomUUID();
        this.lobby.online.put(senior, "lobby");

        this.notifier.onEscalated(new TicketEscalatedEvent(ticket(TicketStage.IN_PROGRESS, Optional.of(senior)),
                Optional.of(this.staff), true, this.staff, senior, "moderator"));

        Assertions.assertTrue(this.port.sent.isEmpty());
    }

    @Test
    void anEscalationWithNobodyFreeGoesToStaffOfThatTierWhoAreOfflineAndWereLastHere() {
        UUID moderator = UUID.randomUUID();
        this.lobby.offlineStaff.add(new ProfileView(moderator, "Senior", "lobby", true, Optional.of("moderator")));
        this.lobby.offlineStaff.add(new ProfileView(UUID.randomUUID(), "Junior", "lobby", true,
                Optional.of("helper")));

        this.notifier.onEscalationUnavailable(new TicketEscalationUnavailableEvent(
                ticket(TicketStage.IN_PROGRESS, Optional.of(this.staff)), Optional.of(this.staff), true, "moderator"));

        Assertions.assertEquals(NoticeKind.ESCALATION, this.port.sent.getFirst().kind());
        Assertions.assertEquals(Set.of(moderator), this.port.sent.getFirst().recipients());
    }

    // --- wording

    @Test
    void whatAPlayerTypedIsShownAsTypedNeverParsed() {
        NoticeTexts.Rendered rendered = this.texts.get().render(new TicketNotice("opened",
                Map.of("owner", "Steve", "description", "<red>where is spawn?")));

        Assertions.assertEquals("New ticket", plain(rendered.title()));
        Assertions.assertTrue(plain(rendered.body()).contains("<red>where is spawn?"), plain(rendered.body()));
    }

    @Test
    void everyTextTheNotifierUsesIsInTheBundledConfigAndAnUnknownOneStillShowsSomething() {
        Assertions.assertTrue(this.texts.get().texts().keySet().containsAll(Set.of("opened", "escalation-wanted",
                "escalated", "claimed", "held", "requeued", "closed", "dropped", "rejected", "removed")));
        Assertions.assertEquals("gone", plain(this.texts.get().render(new TicketNotice("gone", Map.of())).title()));
    }

    // --- the snippet and the binding

    @Test
    void theSnippetLeavesChatOutForNewTicketsBecauseTheLiveAlertIsAlreadyThere(@TempDir Path folder)
            throws IOException {
        Path file = DefaultsSnippetWriter.write(folder);

        Map<Object, ?> parsed = YamlConfigurationLoader.builder().path(file).build().load().childrenMap();
        Assertions.assertEquals(folder.resolve("defaults").resolve("delivery-defaults.yml"), file);
        Assertions.assertEquals(NoticeKind.values().length, parsed.size());
        String text = Files.readString(file);
        Assertions.assertTrue(text.contains("tickers-new:\n  - discord-dm\n"), text);
        Assertions.assertTrue(text.contains("tickers-escalation:\n  - chat\n  - discord-dm\n"), text);
        Assertions.assertTrue(text.contains("tickers-closed:\n  - chat\n\n"), text);
    }

    @Test
    void categoriesAreRegisteredOnStartAndUnclaimedOnShutdownAndASendIsStoredAndPushed() {
        List<String> calls = new ArrayList<>();
        List<TypedNotification<?>> delivered = new ArrayList<>();
        NotificationCategoryRegistry categories = (NotificationCategoryRegistry) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{NotificationCategoryRegistry.class},
                (proxy, method, arguments) -> {
                    calls.add(method.getName() + " " + arguments[0]);
                    return null;
                });
        NotificationDataTypeRegistry dataTypes = new NotificationDataTypeRegistry();
        NotificationService service = service((proxy, method, arguments) -> switch (method.getName()) {
            case "categoryRegistry" -> categories;
            case "dataTypeRegistry" -> dataTypes;
            case "registerJsonRenderable" -> {
                dataTypes.registerPayloadMapping((String) arguments[0], (Class<?>) arguments[1]);
                yield null;
            }
            case "enqueueAndDeliver" -> {
                delivered.add((TypedNotification<?>) arguments[0]);
                Assertions.assertEquals(false, arguments[arguments.length - 1]);
                yield CompletableFuture.completedFuture(null);
            }
            case "clearNotification" -> {
                calls.add("clear " + arguments[0]);
                yield null;
            }
            default -> throw new AssertionError("unexpected call: " + method.getName());
        });
        PnBinding binding = new PnBinding(service, Clock.fixed(NOW, ZoneOffset.UTC), Runnable::run,
                Logger.getLogger("test"));

        binding.register(notice -> this.texts.get().render(notice));
        Assertions.assertEquals(Set.of("tickers-new", "tickers-claimed", "tickers-hold", "tickers-closed",
                "tickers-ended", "tickers-escalation"), dataTypes.dataTypes());
        Assertions.assertTrue(calls.containsAll(List.of("registerCategory tickers-new", "claimDataType tickers-new")));

        binding.send(NoticeKind.NEW, "tickers:new:7", Optional.of(NOW.plusSeconds(60)),
                new TicketNotice("opened", Map.of()), Set.of(this.staff));
        binding.clear("tickers:new:7");
        TypedNotification<?> notification = delivered.getFirst();
        Assertions.assertEquals("tickers:new:7", notification.notifKey());
        Assertions.assertEquals("tickers-new", notification.notifPayloadType());
        Assertions.assertEquals(NOW.plusSeconds(60), notification.notifExpiryTime());
        Assertions.assertEquals(List.of(this.staff), notification.notifTarget().playerUUIDs());
        Assertions.assertTrue(calls.contains("clear tickers:new:7"));

        binding.unregister();
        Assertions.assertTrue(dataTypes.dataTypes().isEmpty());
        Assertions.assertTrue(calls.contains("unclaimDataType tickers-escalation"));
    }

    @Test
    void aKeptNotificationIsStoredAsReadInTheBackgroundAndNeverPushed() {
        List<String> calls = new ArrayList<>();
        List<Runnable> background = new ArrayList<>();
        NotificationService service = service((proxy, method, arguments) -> {
            calls.add(method.getName());
            return null;
        });
        PnBinding binding = new PnBinding(service, Clock.fixed(NOW, ZoneOffset.UTC), background::add,
                Logger.getLogger("test"));

        binding.keep(NoticeKind.CLOSED, "key", new TicketNotice("closed", Map.of()), Set.of(this.owner));
        Assertions.assertTrue(calls.isEmpty());

        background.removeFirst().run();
        // Left unread, it would be pushed the next time they join.
        Assertions.assertEquals(List.of("enqueueNotification", "markSeen"), calls);
    }

    /** A notification service that does what the test says. */
    private static @NotNull NotificationService service(@NotNull InvocationHandler handler) {
        return (NotificationService) Proxy.newProxyInstance(NotificationsTest.class.getClassLoader(),
                new Class<?>[]{NotificationService.class}, handler);
    }

    /** A notification service that only clears, by doing what the test says. */
    private @NotNull NotificationService clearingService(@NotNull Consumer<String> onClear) {
        return service((proxy, method, arguments) -> {
            if (!method.getName().equals("clearNotification")) {
                throw new AssertionError("unexpected call: " + method.getName());
            }
            onClear.accept((String) arguments[0]);
            return null;
        });
    }

    @Test
    void clearingANotificationIsLeftToTheBackgroundBecauseItBlocksOnADatabase() {
        List<String> cleared = new ArrayList<>();
        List<Runnable> background = new ArrayList<>();
        PnBinding binding = new PnBinding(clearingService(cleared::add), Clock.fixed(NOW, ZoneOffset.UTC),
                background::add, Logger.getLogger("test"));

        // Called from a ticket event, on the main thread.
        binding.clear("tickers:new:7");
        Assertions.assertTrue(cleared.isEmpty());

        background.removeFirst().run();
        Assertions.assertEquals(List.of("tickers:new:7"), cleared);
    }

    @Test
    void aClearThatFailsIsLoggedThroughThePluginAndDoesNotStopTheNext() {
        RecordingLog log = new RecordingLog();
        IllegalStateException broken = new IllegalStateException("database down");
        PnBinding binding = new PnBinding(clearingService(key -> {
            throw broken;
        }), Clock.fixed(NOW, ZoneOffset.UTC), Runnable::run, log.logger());

        Assertions.assertDoesNotThrow(() -> binding.clear("tickers:new:7"));

        Assertions.assertEquals(List.of(Level.WARNING), log.levels());
        Assertions.assertSame(broken, log.records().getFirst().getThrown());
    }

    @Test
    void aClearAfterTheModuleHasStoppedIsDroppedQuietly() {
        PnBinding binding = new PnBinding(clearingService(key -> { }), Clock.fixed(NOW, ZoneOffset.UTC), task -> {
            throw new RejectedExecutionException("shut down");
        }, Logger.getLogger("test"));

        Assertions.assertDoesNotThrow(() -> binding.clear("tickers:new:7"));
    }

    @Test
    void theManifestUsesKebabCaseKeysAndTheHostClass() {
        ModuleManifests.assertValid(NotificationsTest.class, "notifications", NotificationsModule.class, true);
    }
}
