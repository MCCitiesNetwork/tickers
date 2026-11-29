package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.Await;
import com.minecraftcitiesnetwork.tickers.ModuleManifests;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.api.ChatReturnApi;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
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
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ChatTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    /** The chat plugin on one server. */
    private static final class FakeChat implements ChatPort {

        private final Set<UUID> here = new HashSet<>();
        private final Map<UUID, String> channels = new HashMap<>();
        private final Map<UUID, List<String>> told = new HashMap<>();
        /** Thrown when a channel is switched, while it is there. */
        private Optional<RuntimeException> broken = Optional.empty();

        @Override
        public boolean isOnlineHere(@NotNull UUID player) {
            return this.here.contains(player);
        }

        @Override
        public @NotNull Optional<String> currentChannel(@NotNull UUID player) {
            return Optional.ofNullable(this.channels.get(player));
        }

        @Override
        public void switchTo(@NotNull UUID player, @NotNull Optional<String> channel) {
            if (this.broken.isPresent()) {
                throw this.broken.get();
            }
            channel.ifPresentOrElse(key -> this.channels.put(player, key), () -> this.channels.remove(player));
        }

        @Override
        public void tell(@NotNull UUID player, @NotNull Component message) {
            this.told.computeIfAbsent(player, ignored -> new ArrayList<>())
                    .add(PlainTextComponentSerializer.plainText().serialize(message));
        }

        @NotNull List<String> toldTo(@NotNull UUID player) {
            return this.told.getOrDefault(player, List.of());
        }
    }

    /** Saved channels, shared by every server as the database is. */
    private static final class FakeReturns implements ChatReturnApi {

        private final Map<UUID, String> saved = new HashMap<>();

        @Override
        public @NotNull CompletableFuture<Void> save(@NotNull UUID player, @NotNull String channel) {
            this.saved.putIfAbsent(player, channel);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public @NotNull CompletableFuture<Optional<String>> take(@NotNull UUID player) {
            return CompletableFuture.completedFuture(Optional.ofNullable(this.saved.remove(player)));
        }
    }

    private final UUID owner = UUID.randomUUID();
    private final UUID lead = UUID.randomUUID();
    private final UUID helper = UUID.randomUUID();
    private final MembershipCache cache = new MembershipCache();
    private final FakeChat chat = new FakeChat();
    private final FakeReturns returns = new FakeReturns();
    private final ChatTexts texts = bundled();
    /** Names as the plugin's resolver gives them. */
    private final Map<UUID, Optional<String>> names = new HashMap<>(Map.of(this.helper, Optional.of("Helper")));
    private final ChatSwitcher switcher = new ChatSwitcher(this.cache, this.chat, this.returns, this.texts,
            Runnable::run, Logger.getLogger("test"));

    private static @NotNull ChatTexts bundled() {
        try (InputStream stream = ChatTest.class.getResourceAsStream("/config.yml")) {
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return ChatTexts.read(YamlConfigurationLoader.builder().source(() -> reader).build().load());
        } catch (IOException ex) {
            throw new AssertionError(ex);
        }
    }

    private @NotNull Optional<TicketMembers> members(@NotNull UUID... helpers) {
        return Optional.of(new TicketMembers(7, this.owner, this.lead, Set.of(helpers)));
    }

    // --- membership

    @Test
    void membersAreTheOwnerLeadAndHelpers() {
        MembershipCache.Change change = this.cache.replace(7, members(this.helper));

        Assertions.assertEquals(Set.of(this.owner, this.lead, this.helper), change.joined());
        Assertions.assertEquals(Set.of(this.owner, this.lead, this.helper), this.cache.membersWith(this.helper));
        Assertions.assertEquals(Optional.of(7L), this.cache.ticketOf(this.owner));
        Assertions.assertTrue(this.cache.membersWith(UUID.randomUUID()).isEmpty());
    }

    @Test
    void aClosedTicketRemovesEveryMember() {
        this.cache.replace(7, members(this.helper));

        MembershipCache.Change change = this.cache.replace(7, Optional.empty());

        Assertions.assertEquals(Set.of(this.owner, this.lead, this.helper), change.left());
        Assertions.assertFalse(this.cache.isMember(this.owner));
        Assertions.assertEquals(Optional.empty(), this.cache.ticketOf(this.lead));
    }

    @Test
    void aTransferSwapsOnlyTheLeadAndSomeoneOnTwoTicketsKeepsTalkingInTheOther() {
        UUID newLead = UUID.randomUUID();
        this.cache.replace(7, members());
        this.cache.replace(9, Optional.of(new TicketMembers(9, UUID.randomUUID(), UUID.randomUUID(), Set.of(this.lead))));

        MembershipCache.Change change = this.cache.replace(7,
                Optional.of(new TicketMembers(7, this.owner, newLead, Set.of())));

        Assertions.assertEquals(Set.of(newLead), change.joined());
        Assertions.assertEquals(Set.of(this.lead), change.left());
        Assertions.assertEquals(Optional.of(9L), this.cache.ticketOf(this.lead));
    }

    // --- switching

    @Test
    void aMemberIsSwitchedInAndRestoredToTheirPreviousChannel() {
        this.chat.here.addAll(Set.of(this.owner, this.lead));
        this.chat.channels.put(this.lead, "carbon:staff");

        this.switcher.sync(7, members(), this.names);

        Assertions.assertEquals(Optional.of(ChatPort.TICKET_CHANNEL), this.chat.currentChannel(this.lead));
        Assertions.assertEquals(Optional.of(ChatPort.TICKET_CHANNEL), this.chat.currentChannel(this.owner));

        this.switcher.sync(7, Optional.empty(), this.names);

        Assertions.assertEquals(Optional.of("carbon:staff"), this.chat.currentChannel(this.lead));
        // The owner was in the default channel, and is back in it.
        Assertions.assertEquals(Optional.empty(), this.chat.currentChannel(this.owner));
        Assertions.assertTrue(this.returns.saved.isEmpty());
    }

    @Test
    void whenChatStartsTheOwnerIsToldItIsSavedAndNobodyIsToldThatEveryoneJoined() {
        this.chat.here.addAll(Set.of(this.owner, this.lead));

        this.switcher.sync(7, members(), this.names);

        Assertions.assertEquals(2, this.chat.toldTo(this.owner).size());
        Assertions.assertTrue(this.chat.toldTo(this.owner).get(1).contains("saved"), this.chat.toldTo(this.owner).toString());
        Assertions.assertEquals(1, this.chat.toldTo(this.lead).size());
    }

    @Test
    void aHelperJoiningAndLeavingIsAnnouncedToTheOthersOnThisServerOnly() {
        this.chat.here.addAll(Set.of(this.owner, this.helper));
        this.switcher.sync(7, members(), this.names);
        int before = this.chat.toldTo(this.owner).size();

        this.switcher.sync(7, members(this.helper), this.names);
        this.switcher.sync(7, members(), this.names);

        List<String> since = this.chat.toldTo(this.owner).subList(before, this.chat.toldTo(this.owner).size());
        Assertions.assertEquals(2, since.size());
        Assertions.assertTrue(since.getFirst().contains("Helper joined") && since.get(1).contains("Helper left"),
                since.toString());
        // The lead is on another server, which tells them itself.
        Assertions.assertTrue(this.chat.toldTo(this.lead).isEmpty());
        // The helper was moved in, then back out.
        Assertions.assertEquals(Optional.empty(), this.chat.currentChannel(this.helper));
    }

    @Test
    void someoneWhoSwitchedAwayThemselvesIsNotMovedWhenTheTicketEnds() {
        this.chat.here.add(this.owner);
        this.chat.channels.put(this.owner, "carbon:global");
        this.switcher.sync(7, members(), this.names);
        this.chat.channels.put(this.owner, "carbon:trade");

        this.switcher.sync(7, Optional.empty(), this.names);

        Assertions.assertEquals(Optional.of("carbon:trade"), this.chat.currentChannel(this.owner));
    }

    // --- transcripts

    @Test
    void onlyMessagesFromLocalSendersInTicketChatAreWrittenToTheTranscript() {
        List<String> written = new ArrayList<>();
        TranscriptRecorder recorder = new TranscriptRecorder(this.cache,
                (ticketId, sender, text, time) -> written.add(ticketId + " " + text + " " + time),
                Clock.fixed(NOW, ZoneOffset.UTC));
        this.cache.replace(7, members());

        Assertions.assertTrue(recorder.record(this.owner, true, ChatPort.TICKET_CHANNEL, "<red>hello"));
        Assertions.assertFalse(recorder.record(this.owner, false, ChatPort.TICKET_CHANNEL, "from elsewhere"));
        Assertions.assertFalse(recorder.record(this.owner, true, "carbon:global", "public"));
        Assertions.assertFalse(recorder.record(UUID.randomUUID(), true, ChatPort.TICKET_CHANNEL, "not a member"));

        Assertions.assertEquals(List.of("7 <red>hello " + NOW), written);
    }

    // --- keeping membership in step with ticket events

    /** Member lookups that answer only when the test completes them, in the order they were asked. */
    private final List<CompletableFuture<Optional<TicketMembers>>> lookups = new ArrayList<>();
    private final List<Set<UUID>> namesAskedFor = new ArrayList<>();
    private Supplier<CompletableFuture<Map<UUID, Optional<String>>>> namesLookup =
            () -> CompletableFuture.completedFuture(this.names);

    private final RecordingLog listenerLog = new RecordingLog();

    /** The retries waiting for their turn. The test runs them itself, so none of them sleeps. */
    private final List<Runnable> retries = new ArrayList<>();
    /** How long each retry was asked to wait, in the order they were asked for. */
    private final List<Duration> retryWaits = new ArrayList<>();
    private int retriesCancelled;
    private final Later later = (wait, task) -> {
        this.retryWaits.add(wait);
        this.retries.add(task);
        return () -> {
            if (this.retries.remove(task)) {
                this.retriesCancelled++;
            }
        };
    };

    /** The wait is over for the retry that has waited longest. */
    private void runRetry() {
        this.retries.removeFirst().run();
    }

    private @NotNull CompletableFuture<Optional<TicketMembers>> lastLookup() {
        return this.lookups.getLast();
    }

    private static @NotNull IllegalStateException down() {
        return new IllegalStateException("database down");
    }

    private @NotNull MembershipListener listener() {
        return listener(Runnable::run, Duration.ofMinutes(1));
    }

    private @NotNull MembershipListener listener(@NotNull Executor mainThread, @NotNull Duration lookupTimeout) {
        return new MembershipListener(new MemberLookups() {
            @Override
            public @NotNull CompletableFuture<Optional<TicketMembers>> ofTicket(long ticketId) {
                return pendingLookup();
            }

            @Override
            public @NotNull CompletableFuture<Optional<TicketMembers>> ofPlayer(@NotNull UUID player) {
                return pendingLookup();
            }

            @Override
            public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players) {
                ChatTest.this.namesAskedFor.add(Set.copyOf(players));
                return ChatTest.this.namesLookup.get();
            }
        }, this.cache, this.switcher, this.chat::isOnlineHere, mainThread, this.later, this.listenerLog.logger(),
                lookupTimeout);
    }

    private @NotNull TicketClaimedEvent claimed() {
        return new TicketClaimedEvent(ticket(TicketStage.IN_PROGRESS), Optional.of(this.lead), true);
    }

    private @NotNull TicketClosedEvent closed() {
        return new TicketClosedEvent(ticket(TicketStage.FINISHED), Optional.of(this.lead), true, List.of());
    }

    private @NotNull CompletableFuture<Optional<TicketMembers>> pendingLookup() {
        CompletableFuture<Optional<TicketMembers>> lookup = new CompletableFuture<>();
        this.lookups.add(lookup);
        return lookup;
    }

    private @NotNull Ticket ticket(@NotNull TicketStage stage) {
        return new Ticket(7, "help", "question", this.owner, "help me", "lobby", NOW, stage, Optional.of(this.lead));
    }

    @Test
    void anOlderLookupThatAnswersLastDoesNotUndoANewerOne() {
        MembershipListener listener = listener();

        // Claimed, then closed straight away. Each event looks the members up.
        listener.onClaimed(claimed());
        listener.onClosed(closed());
        // The close's lookup answers first: nobody is on the ticket any more.
        this.lookups.get(1).complete(Optional.empty());
        // The claim's lookup read the database before the close and answers late.
        this.lookups.get(0).complete(members());

        Assertions.assertFalse(this.cache.isMember(this.owner));
        Assertions.assertFalse(this.cache.isMember(this.lead));
    }

    @Test
    void lookupsThatAnswerInOrderAreEachApplied() {
        MembershipListener listener = listener();

        listener.onClaimed(claimed());
        this.lookups.get(0).complete(members());
        Assertions.assertTrue(this.cache.isMember(this.owner));

        listener.onClosed(closed());
        this.lookups.get(1).complete(Optional.empty());
        Assertions.assertFalse(this.cache.isMember(this.owner));
    }

    @Test
    void aJoiningPlayersLookupThatAnswersLateDoesNotUndoANewerEvent() {
        MembershipListener listener = listener();

        // The owner arrives on this server while their ticket is being closed.
        listener.seed(this.owner);
        listener.onClosed(closed());
        this.lookups.get(1).complete(Optional.empty());
        this.lookups.get(0).complete(members());

        Assertions.assertFalse(this.cache.isMember(this.owner));
    }

    @Test
    void aLookupThatFailsTwiceAndThenAnswersStillRemovesTheMembersOfAFinishedTicket() {
        MembershipListener listener = listener();
        listener.onClaimed(claimed());
        this.lookups.get(0).complete(members());

        listener.onClosed(closed());
        lastLookup().completeExceptionally(down());
        // Not asked again at once: the database that just failed is given time.
        Assertions.assertEquals(2, this.lookups.size());
        runRetry();
        lastLookup().completeExceptionally(down());
        runRetry();
        // No other event comes for a finished ticket: given up on, its members would stay in its chat for good.
        Assertions.assertEquals(4, this.lookups.size());
        lastLookup().complete(Optional.empty());

        Assertions.assertFalse(this.cache.isMember(this.owner));
        Assertions.assertFalse(this.cache.isMember(this.lead));
        Assertions.assertEquals(List.of(Duration.ofSeconds(1), Duration.ofSeconds(2)), this.retryWaits);
        assertNothingLeftBehind(listener);
    }

    private void assertNothingLeftBehind(@NotNull MembershipListener listener) {
        Assertions.assertEquals(0, listener.waiting());
        Assertions.assertEquals(0, listener.remembered());
        Assertions.assertEquals(0, listener.seedsRemembered());
        Assertions.assertEquals(0, listener.retriesWaiting());
        Assertions.assertTrue(this.retries.isEmpty());
    }

    @Test
    void aJoiningPlayersLookupThatFailsIsTriedAgainAndPutsThemBackInTheirTicketChat() {
        this.chat.here.add(this.owner);
        MembershipListener listener = listener();

        listener.seed(this.owner);
        lastLookup().completeExceptionally(down());
        runRetry();
        lastLookup().complete(members());

        Assertions.assertEquals(2, this.lookups.size());
        Assertions.assertTrue(this.cache.isMember(this.owner));
        Assertions.assertEquals(Optional.of(ChatPort.TICKET_CHANNEL), this.chat.currentChannel(this.owner));
        assertNothingLeftBehind(listener);
    }

    @Test
    void aRetryForAPlayerWhoHasLeftDoesNothing() {
        this.chat.here.add(this.owner);
        MembershipListener listener = listener();
        listener.seed(this.owner);
        lastLookup().completeExceptionally(down());

        this.chat.here.remove(this.owner);
        runRetry();

        // Not asked again, and not waiting to be.
        Assertions.assertEquals(1, this.lookups.size());
        assertNothingLeftBehind(listener);
    }

    @Test
    void aPlayerWhoJoinsTwiceWhileLookupsFailIsTriedAgainForTheLastJoinOnly() {
        this.chat.here.add(this.owner);
        MembershipListener listener = listener();
        listener.seed(this.owner);
        lastLookup().completeExceptionally(down());
        // They leave and join again while the database is still down.
        listener.seed(this.owner);
        lastLookup().completeExceptionally(down());
        Assertions.assertEquals(2, this.retries.size());

        // The first join's wait is over: the second join's lookup stands in for it.
        runRetry();
        Assertions.assertEquals(2, this.lookups.size());
        Assertions.assertEquals(1, this.retries.size());
        Assertions.assertEquals(1, listener.waiting());
        // The second join's is tried, for as long as it fails.
        runRetry();
        lastLookup().completeExceptionally(down());
        Assertions.assertEquals(1, this.retries.size());
        runRetry();
        lastLookup().complete(members());

        Assertions.assertEquals(4, this.lookups.size());
        Assertions.assertTrue(this.cache.isMember(this.owner));
        assertNothingLeftBehind(listener);
    }

    @Test
    void aRetryIsNotMadeOnceANewerLookupOfTheSameTicketIsBack() {
        MembershipListener listener = listener();
        listener.onClaimed(claimed());
        lastLookup().completeExceptionally(down());

        // The close's lookup is newer than the claim's, and answers while the claim's waits to be tried again.
        listener.onClosed(closed());
        lastLookup().complete(Optional.empty());
        runRetry();

        Assertions.assertEquals(2, this.lookups.size());
        Assertions.assertFalse(this.cache.isMember(this.owner));
        assertNothingLeftBehind(listener);
    }

    @Test
    void aLookupIsTriedForAsLongAsItFailsWithAWaitThatGrowsToAMinuteAndIsLoggedOnceUntilItWorks() {
        MembershipListener listener = listener();
        listener.onClaimed(claimed());
        lastLookup().complete(members());

        listener.onClosed(closed());
        for (int failure = 0; failure < 9; failure++) {
            lastLookup().completeExceptionally(down());
            runRetry();
        }

        Assertions.assertEquals(List.of(1L, 2L, 4L, 8L, 16L, 32L, 60L, 60L, 60L),
                this.retryWaits.stream().map(Duration::toSeconds).toList());
        // A stall of ten minutes is some twenty failures: the first one says all there is to say.
        Assertions.assertEquals(1, this.listenerLog.records().size());

        lastLookup().complete(Optional.empty());
        Assertions.assertFalse(this.cache.isMember(this.owner));
        assertNothingLeftBehind(listener);
        // It has worked since, so the next failure is news again, and starts from the shortest wait.
        listener.onClaimed(claimed());
        lastLookup().completeExceptionally(down());
        Assertions.assertEquals(2, this.listenerLog.records().size());
        Assertions.assertEquals(Duration.ofSeconds(1), this.retryWaits.getLast());
    }

    @Test
    void closingCancelsEveryRetryAndNoneIsStartedAfterwards() {
        MembershipListener listener = listener();
        listener.onClaimed(claimed());
        listener.onClosed(closed());
        this.lookups.get(0).completeExceptionally(down());
        Assertions.assertEquals(1, this.retries.size());

        listener.close();

        Assertions.assertEquals(1, this.retriesCancelled);
        // A lookup still on its way when the module stopped fails later: it is not tried again either.
        this.lookups.get(1).completeExceptionally(down());
        Assertions.assertEquals(2, this.lookups.size());
        assertNothingLeftBehind(listener);
    }

    @Test
    void anOlderAnswerThatArrivesAfterANewerLookupFailedIsNotApplied() {
        MembershipListener listener = listener();

        listener.onClaimed(claimed());
        listener.onClosed(closed());
        this.lookups.get(1).completeExceptionally(down());
        // The claim's answer is older than the close that could not be looked up.
        this.lookups.get(0).complete(members());

        Assertions.assertFalse(this.cache.isMember(this.owner));
    }

    @Test
    void anAnswerThatCannotBeAppliedIsLoggedAndCountedAsBackLikeAnyOther() {
        this.chat.here.add(this.owner);
        IllegalStateException broken = new IllegalStateException("the chat plugin threw");
        this.chat.broken = Optional.of(broken);
        MembershipListener listener = listener();

        listener.onClaimed(claimed());
        this.lookups.get(0).complete(members());

        Assertions.assertSame(broken, this.listenerLog.records().getFirst().getThrown());
        // Still counted as in the air, it would keep a number for every ticket until the server stopped.
        Assertions.assertEquals(0, listener.remembered());
        this.chat.broken = Optional.empty();
        listener.onClosed(closed());
        listener.onClaimed(claimed());
        this.lookups.get(2).complete(members());
        this.lookups.get(1).complete(Optional.empty());
        Assertions.assertEquals(0, listener.remembered());
    }

    @Test
    void aJoiningPlayersAnswerThatCannotBeAppliedIsLoggedToo() {
        this.chat.here.add(this.owner);
        IllegalStateException broken = new IllegalStateException("the chat plugin threw");
        this.chat.broken = Optional.of(broken);
        MembershipListener listener = listener();

        listener.seed(this.owner);
        this.lookups.get(0).complete(members());

        Assertions.assertSame(broken, this.listenerLog.records().getFirst().getThrown());
        Assertions.assertEquals(0, listener.remembered());
    }

    @Test
    void aLookupThatNeverAnswersCountsAsFailedAndIsTriedAgain() throws Exception {
        ExecutorService mainThread = Executors.newSingleThreadExecutor();
        try {
            MembershipListener listener = listener(mainThread, Duration.ofMillis(50));
            mainThread.submit(() -> listener.onClosed(closed())).get(5, TimeUnit.SECONDS);

            // Its time ran out, so it waits to be tried again.
            Assertions.assertTrue(Await.until(() -> CompletableFuture.supplyAsync(
                    () -> this.retries.size() == 1, mainThread).join()));
            mainThread.submit(this::runRetry).get(5, TimeUnit.SECONDS);
            // The second try's time runs out as well, and it answers on the third.
            Assertions.assertTrue(Await.until(() -> CompletableFuture.supplyAsync(
                    () -> this.retries.size() == 1 && this.lookups.size() == 2, mainThread).join()));
            mainThread.submit(() -> {
                runRetry();
                lastLookup().complete(Optional.empty());
            }).get(5, TimeUnit.SECONDS);

            // Nothing is left waiting or remembered, though two lookups never answered at all.
            Assertions.assertTrue(CompletableFuture.supplyAsync(() -> this.lookups.size() == 3
                    && listener.waiting() == 0 && listener.remembered() == 0 && listener.retriesWaiting() == 0,
                    mainThread).get(5, TimeUnit.SECONDS));
            Assertions.assertEquals(1, this.listenerLog.records().size());
        } finally {
            mainThread.shutdownNow();
        }
    }

    @Test
    void nothingIsRememberedOnceNoLookupIsInTheAir() {
        MembershipListener listener = listener();

        listener.onClaimed(claimed());
        listener.onClosed(closed());
        Assertions.assertEquals(0, listener.remembered());
        this.lookups.get(1).complete(Optional.empty());
        Assertions.assertEquals(1, listener.remembered());
        this.lookups.get(0).complete(members());

        // Every ticket ever seen would otherwise be remembered until the server stopped.
        Assertions.assertEquals(0, listener.remembered());
        Assertions.assertFalse(this.cache.isMember(this.owner));
    }

    @Test
    void someoneWhoJoinsOrLeavesIsAnnouncedByTheNameThePluginKnowsThemBy() {
        this.chat.here.add(this.owner);
        MembershipListener listener = listener();
        listener.onClaimed(claimed());
        this.lookups.get(0).complete(members());
        int before = this.chat.toldTo(this.owner).size();

        listener.onClaimed(claimed());
        this.lookups.get(1).complete(members(this.helper));
        listener.onClaimed(claimed());
        this.lookups.get(2).complete(members());

        // The helper is on another server: their name comes from the plugin, not from this server's files.
        Assertions.assertEquals(List.of("TICKET » Helper joined the ticket chat.", "TICKET » Helper left the ticket chat."),
                this.chat.toldTo(this.owner).subList(before, this.chat.toldTo(this.owner).size()));
        // Asked for everyone who may be named: those on the ticket before, and those on it now.
        Assertions.assertTrue(this.namesAskedFor.get(2).contains(this.helper));
    }

    @Test
    void whenNamesCannotBeLookedUpMembershipIsStillAppliedWithShortIds() {
        this.chat.here.add(this.owner);
        this.namesLookup = () -> CompletableFuture.failedFuture(down());
        MembershipListener listener = listener();
        listener.onClaimed(claimed());
        this.lookups.get(0).complete(members());
        int before = this.chat.toldTo(this.owner).size();

        listener.onClaimed(claimed());
        this.lookups.get(1).complete(members(this.helper));

        Assertions.assertTrue(this.cache.isMember(this.helper));
        Assertions.assertEquals(List.of("TICKET » " + this.helper.toString().substring(0, 8) + " joined the ticket chat."),
                this.chat.toldTo(this.owner).subList(before, this.chat.toldTo(this.owner).size()));
    }

    @Test
    void lookupsForDifferentTicketsDoNotHoldEachOtherBack() {
        MembershipListener listener = listener();
        UUID otherOwner = UUID.randomUUID();
        UUID otherLead = UUID.randomUUID();
        Ticket other = new Ticket(8, "help", "question", otherOwner, "help me", "lobby", NOW,
                TicketStage.IN_PROGRESS, Optional.of(otherLead));

        listener.onClaimed(claimed());
        listener.onClaimed(new TicketClaimedEvent(other, Optional.of(otherLead), true));
        this.lookups.get(1).complete(Optional.of(new TicketMembers(8, otherOwner, otherLead, Set.of())));
        this.lookups.get(0).complete(members());

        Assertions.assertTrue(this.cache.isMember(this.owner));
        Assertions.assertTrue(this.cache.isMember(otherOwner));
    }

    @Test
    void whoIsOnThisServerIsKnownWithoutAskingTheServerSoChatThreadsCanAsk() throws Exception {
        LocalSenders senders = new LocalSenders();
        UUID sender = UUID.randomUUID();
        senders.joined(sender);

        // Asked from another thread, as CarbonChat does when it handles a message.
        ExecutorService chatThread = Executors.newSingleThreadExecutor();
        try {
            Assertions.assertTrue(chatThread.submit(() -> senders.isHere(sender)).get(10, TimeUnit.SECONDS));
            senders.left(sender);
            Assertions.assertFalse(chatThread.submit(() -> senders.isHere(sender)).get(10, TimeUnit.SECONDS));
        } finally {
            chatThread.shutdownNow();
        }
        Assertions.assertFalse(senders.isHere(UUID.randomUUID()));
    }

    @Test
    void theBundledConfigParsesAndTheManifestIsValid() {
        Assertions.assertEquals("#", this.texts.quickPrefix());
        Assertions.assertEquals("tc", this.texts.commandName());
        ModuleManifests.assertValid(ChatTest.class, "chat", ChatModule.class, false);
    }
}
