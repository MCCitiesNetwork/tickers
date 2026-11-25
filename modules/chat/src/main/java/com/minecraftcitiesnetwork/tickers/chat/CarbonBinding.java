package com.minecraftcitiesnetwork.tickers.chat;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.draycia.carbon.api.CarbonChat;
import net.draycia.carbon.api.CarbonChatProvider;
import net.draycia.carbon.api.channels.ChannelPermissionResult;
import net.draycia.carbon.api.channels.ChannelPermissions;
import net.draycia.carbon.api.channels.ChatChannel;
import net.draycia.carbon.api.event.CarbonEventSubscription;
import net.draycia.carbon.api.event.events.CarbonChatEvent;
import net.draycia.carbon.api.users.CarbonPlayer;
import net.kyori.adventure.audience.Audience;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.Placeholder;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Server;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The only class that names CarbonChat's types. Nothing here may be touched unless it is enabled. */
public final class CarbonBinding implements ChatPort {

    /** After every other subscriber, so what is saved is what was finally said. */
    private static final int LAST = 100;

    private final CarbonChat carbon;
    private final Server server;
    private final Key ticketKey = Key.key(TICKET_CHANNEL);
    private @Nullable CarbonEventSubscription<CarbonChatEvent> subscription;

    private CarbonBinding(@NotNull CarbonChat carbon, @NotNull Server server) {
        this.carbon = carbon;
        this.server = server;
    }

    public static @NotNull CarbonBinding create(@NotNull Server server) {
        return new CarbonBinding(CarbonChatProvider.carbonChat(), server);
    }

    /**
     * Registers the ticket channel, and starts saving what is said in it.
     *
     * @param senders who is on this server, so each message is saved by its sender's server only
     */
    public void register(@NotNull MembershipCache cache, @NotNull ChatTexts texts,
                         @NotNull TranscriptRecorder recorder, @NotNull LocalSenders senders) {
        if (this.carbon.channelRegistry().channel(this.ticketKey) == null) {
            this.carbon.channelRegistry().register(new TicketChannel(cache, texts, senders));
        }
        this.subscription = this.carbon.eventHandler().subscribe(CarbonChatEvent.class, LAST, false, event -> {
            ChatChannel channel = event.chatChannel();
            if (channel == null) {
                return;
            }
            UUID sender = event.sender().uuid();
            // Not the server's own player list: this runs on a chat or messaging thread.
            recorder.record(sender, senders.isHere(sender), channel.key().asString(),
                    PlainTextComponentSerializer.plainText().serialize(event.message()));
        });
    }

    /** CarbonChat cannot forget a channel, so it stays, with nobody allowed in it. Saving stops. */
    public void unregister() {
        if (this.subscription != null) {
            this.subscription.dispose();
            this.subscription = null;
        }
    }

    private @NotNull Optional<CarbonPlayer> local(@NotNull UUID player) {
        for (CarbonPlayer online : this.carbon.server().players()) {
            if (online.uuid().equals(player)) {
                return Optional.of(online);
            }
        }
        return Optional.empty();
    }

    @Override
    public boolean isOnlineHere(@NotNull UUID player) {
        return this.server.getPlayer(player) != null;
    }

    @Override
    public @NotNull Optional<String> currentChannel(@NotNull UUID player) {
        return local(player).map(CarbonPlayer::selectedChannel).map(channel -> channel.key().asString());
    }

    @Override
    public void switchTo(@NotNull UUID player, @NotNull Optional<String> channel) {
        local(player).ifPresent(found -> {
            ChatChannel target = channel.filter(Key::parseable).map(Key::key)
                    .map(this.carbon.channelRegistry()::channel).orElse(null);
            // null selects the default channel.
            found.selectedChannel(target);
        });
    }

    @Override
    public void tell(@NotNull UUID player, @NotNull Component message) {
        local(player).ifPresent(found -> found.sendMessage(message));
    }

    @Override
    public @NotNull String nameOf(@NotNull UUID player) {
        return local(player).map(CarbonPlayer::username).orElseGet(() -> Optional
                .ofNullable(this.server.getOfflinePlayer(player).getName())
                .orElseGet(() -> player.toString().substring(0, 8)));
    }

    /**
     * The one channel every ticket shares. Who hears a message depends on who sent it. CarbonChat
     * calls a channel from its chat, command and messaging threads, so nothing here may ask the
     * server for its players; the methods of {@link ChatPort} above are main thread only.
     */
    private final class TicketChannel implements ChatChannel {

        private final MembershipCache cache;
        private final ChatTexts texts;
        private final LocalSenders senders;
        private final ChannelPermissions permissions;

        TicketChannel(@NotNull MembershipCache cache, @NotNull ChatTexts texts, @NotNull LocalSenders senders) {
            this.cache = cache;
            this.texts = texts;
            this.senders = senders;
            // Asked every time, not cached: people join and leave tickets all the time.
            this.permissions = ChannelPermissions.uniformDynamic(player -> cache.isMember(player.uuid())
                    ? ChannelPermissionResult.allowed()
                    : ChannelPermissionResult.denied(ChatTexts.plain(texts.notMember())));
        }

        @Override
        public @NotNull Key key() {
            return CarbonBinding.this.ticketKey;
        }

        @Override
        public ChannelPermissions permissions() {
            return this.permissions;
        }

        /** The members of the sender's ticket who are on this server. Other servers work out their own. */
        @Override
        public List<Audience> recipients(CarbonPlayer sender) {
            // CarbonChat asks on a chat, command or messaging thread, so the server's own player list
            // is not asked; CarbonChat's user manager is its own to call from any thread.
            List<Audience> recipients = new ArrayList<>();
            for (UUID member : this.cache.membersWith(sender.uuid())) {
                if (this.senders.isHere(member)) {
                    CarbonPlayer here = CarbonBinding.this.carbon.userManager().user(member).getNow(null);
                    if (here != null) {
                        recipients.add(here);
                    }
                }
            }
            return recipients;
        }

        @Override
        public Component render(CarbonPlayer sender, Audience recipient, Component message,
                                Component originalMessage) {
            return MiniMessage.miniMessage().deserialize(this.texts.format(),
                    Placeholder.component("name", sender.displayName()), Placeholder.component("message", message));
        }

        @Override
        public @Nullable String quickPrefix() {
            return this.texts.quickPrefix().isEmpty() ? null : this.texts.quickPrefix();
        }

        @Override
        public boolean shouldRegisterCommands() {
            return true;
        }

        @Override
        public String commandName() {
            return this.texts.commandName();
        }

        @Override
        public List<String> commandAliases() {
            return List.of();
        }

        @Override
        public double radius() {
            return -1;
        }

        @Override
        public boolean emptyRadiusRecipientsMessage() {
            return false;
        }

        @Override
        public long cooldown() {
            return -1;
        }

        @Override
        public long playerCooldown(CarbonPlayer player) {
            return 0;
        }

        @Override
        public long startCooldown(CarbonPlayer player) {
            return 0;
        }

        @Override
        public boolean shouldCrossServer() {
            return true;
        }
    }
}
