package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.ChatReturnApi;
import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Moves people into ticket chat when they become part of a ticket, and back to the channel they
 * were in when they leave it. Every server runs this for every ticket; each acts only for the
 * players who are on it, so everyone is moved and told once.
 */
public final class ChatSwitcher {

    private final MembershipCache cache;
    private final ChatPort chat;
    private final ChatReturnApi returns;
    private final ChatTexts texts;
    private final Executor mainThread;
    private final Logger logger;

    public ChatSwitcher(@NotNull MembershipCache cache, @NotNull ChatPort chat, @NotNull ChatReturnApi returns,
                        @NotNull ChatTexts texts, @NotNull Executor mainThread, @NotNull Logger logger) {
        this.cache = cache;
        this.chat = chat;
        this.returns = returns;
        this.texts = texts;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    /**
     * Brings the chat in line with who is on a ticket now. Main thread only.
     *
     * @param current the ticket's members; empty when nobody is handling it any more
     * @param names   the names to announce people by; someone missing is shown by the start of their UUID
     */
    public void sync(long ticketId, @NotNull Optional<TicketMembers> current,
                     @NotNull Map<UUID, Optional<String>> names) {
        Set<UUID> before = this.cache.membersOf(ticketId);
        MembershipCache.Change change = this.cache.replace(ticketId, current);
        Set<UUID> now = this.cache.membersOf(ticketId);
        boolean started = before.isEmpty() && !now.isEmpty();
        for (UUID joined : change.joined()) {
            // Those already on the ticket hear of a newcomer; when chat starts, everyone is new.
            if (!started) {
                tellOthers(before, joined, this.texts.joined(), names);
            }
            if (this.chat.isOnlineHere(joined)) {
                moveIn(joined, current.filter(members -> members.owner().equals(joined)).isPresent());
            }
        }
        for (UUID left : change.left()) {
            tellOthers(now, left, this.texts.left(), names);
            if (this.chat.isOnlineHere(left) && !this.cache.isMember(left)) {
                moveBack(left);
            }
        }
    }

    private void tellOthers(@NotNull Set<UUID> members, @NotNull UUID about, @NotNull String template,
                            @NotNull Map<UUID, Optional<String>> names) {
        String name = NameResolverApi.display(about, names);
        for (UUID member : members) {
            if (!member.equals(about) && this.chat.isOnlineHere(member)) {
                this.chat.tell(member, ChatTexts.named(template, name));
            }
        }
    }

    private void moveIn(@NotNull UUID player, boolean owner) {
        Optional<String> current = this.chat.currentChannel(player);
        if (current.filter(ChatPort.TICKET_CHANNEL::equals).isEmpty()) {
            // Saved first, and only if nothing is saved: the first channel is the one to go back to.
            this.returns.save(player, current.orElse("")).exceptionally(thrown -> failed("save", thrown));
            this.chat.switchTo(player, Optional.of(ChatPort.TICKET_CHANNEL));
        }
        this.chat.tell(player, this.texts.switchedInMessage());
        if (owner) {
            // The owner did not choose to be recorded, so they are told that they are.
            this.chat.tell(player, ChatTexts.plain(this.texts.savedNotice()));
        }
    }

    private void moveBack(@NotNull UUID player) {
        this.returns.take(player).thenAcceptAsync(saved -> {
            if (!this.chat.isOnlineHere(player) || this.cache.isMember(player)) {
                return;
            }
            // Only people still talking in ticket chat are moved: someone who switched away stays put.
            if (this.chat.currentChannel(player).filter(ChatPort.TICKET_CHANNEL::equals).isPresent()) {
                this.chat.switchTo(player, saved.filter(channel -> !channel.isEmpty()));
            }
            this.chat.tell(player, ChatTexts.plain(this.texts.switchedBack()));
        }, this.mainThread).exceptionally(thrown -> failed("restore", thrown));
    }

    private <T> T failed(@NotNull String what, @NotNull Throwable thrown) {
        this.logger.log(Level.WARNING, "Could not " + what + " a player's chat channel.", thrown);
        return null;
    }
}
