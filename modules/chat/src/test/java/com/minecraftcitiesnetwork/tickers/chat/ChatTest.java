package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.ModuleManifests;
import com.minecraftcitiesnetwork.tickers.api.ChatReturnApi;
import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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
            channel.ifPresentOrElse(key -> this.channels.put(player, key), () -> this.channels.remove(player));
        }

        @Override
        public void tell(@NotNull UUID player, @NotNull Component message) {
            this.told.computeIfAbsent(player, ignored -> new ArrayList<>())
                    .add(PlainTextComponentSerializer.plainText().serialize(message));
        }

        @Override
        public @NotNull String nameOf(@NotNull UUID player) {
            return "P-" + player.toString().substring(0, 4);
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

        this.switcher.sync(7, members());

        Assertions.assertEquals(Optional.of(ChatPort.TICKET_CHANNEL), this.chat.currentChannel(this.lead));
        Assertions.assertEquals(Optional.of(ChatPort.TICKET_CHANNEL), this.chat.currentChannel(this.owner));

        this.switcher.sync(7, Optional.empty());

        Assertions.assertEquals(Optional.of("carbon:staff"), this.chat.currentChannel(this.lead));
        // The owner was in the default channel, and is back in it.
        Assertions.assertEquals(Optional.empty(), this.chat.currentChannel(this.owner));
        Assertions.assertTrue(this.returns.saved.isEmpty());
    }

    @Test
    void whenChatStartsTheOwnerIsToldItIsSavedAndNobodyIsToldThatEveryoneJoined() {
        this.chat.here.addAll(Set.of(this.owner, this.lead));

        this.switcher.sync(7, members());

        Assertions.assertEquals(2, this.chat.toldTo(this.owner).size());
        Assertions.assertTrue(this.chat.toldTo(this.owner).get(1).contains("saved"), this.chat.toldTo(this.owner).toString());
        Assertions.assertEquals(1, this.chat.toldTo(this.lead).size());
    }

    @Test
    void aHelperJoiningAndLeavingIsAnnouncedToTheOthersOnThisServerOnly() {
        this.chat.here.addAll(Set.of(this.owner, this.helper));
        this.switcher.sync(7, members());
        int before = this.chat.toldTo(this.owner).size();

        this.switcher.sync(7, members(this.helper));
        this.switcher.sync(7, members());

        List<String> since = this.chat.toldTo(this.owner).subList(before, this.chat.toldTo(this.owner).size());
        Assertions.assertEquals(2, since.size());
        Assertions.assertTrue(since.getFirst().contains("joined") && since.get(1).contains("left"), since.toString());
        // The lead is on another server, which tells them itself.
        Assertions.assertTrue(this.chat.toldTo(this.lead).isEmpty());
        // The helper was moved in, then back out.
        Assertions.assertEquals(Optional.empty(), this.chat.currentChannel(this.helper));
    }

    @Test
    void someoneWhoSwitchedAwayThemselvesIsNotMovedWhenTheTicketEnds() {
        this.chat.here.add(this.owner);
        this.chat.channels.put(this.owner, "carbon:global");
        this.switcher.sync(7, members());
        this.chat.channels.put(this.owner, "carbon:trade");

        this.switcher.sync(7, Optional.empty());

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
