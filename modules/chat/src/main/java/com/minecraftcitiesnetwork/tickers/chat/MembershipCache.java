package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * Who is on which ticket's chat, kept in memory on every server. The chat plugin asks for a
 * message's recipients on its own chat, command and messaging threads, on every server the
 * message reaches, so the answer must be here and not in the database. Ticket events keep it
 * current. Safe from any thread.
 */
public final class MembershipCache {

    private final Map<Long, Set<UUID>> members = new HashMap<>();
    /** The ticket each player talks in. Someone on two tickets talks in the one they joined last. */
    private final Map<UUID, Long> talkingIn = new HashMap<>();

    /** What changed when a ticket's members were replaced. */
    public record Change(@NotNull Set<UUID> joined, @NotNull Set<UUID> left) {
    }

    /**
     * Replaces a ticket's members.
     *
     * @param current who is on it now; empty when nobody is handling it any more
     */
    public synchronized @NotNull Change replace(long ticketId, @NotNull Optional<TicketMembers> current) {
        Set<UUID> before = this.members.getOrDefault(ticketId, Set.of());
        Set<UUID> now = current.map(TicketMembers::all).orElse(Set.of());
        Set<UUID> joined = new HashSet<>(now);
        joined.removeAll(before);
        Set<UUID> left = new HashSet<>(before);
        left.removeAll(now);
        if (now.isEmpty()) {
            this.members.remove(ticketId);
        } else {
            this.members.put(ticketId, now);
        }
        joined.forEach(player -> this.talkingIn.put(player, ticketId));
        for (UUID player : left) {
            if (Long.valueOf(ticketId).equals(this.talkingIn.get(player))) {
                // If they are on another ticket as well, they carry on talking there.
                Optional<Long> other = this.members.entrySet().stream()
                        .filter(entry -> entry.getValue().contains(player)).map(Map.Entry::getKey).findFirst();
                if (other.isPresent()) {
                    this.talkingIn.put(player, other.get());
                } else {
                    this.talkingIn.remove(player);
                }
            }
        }
        return new Change(Set.copyOf(joined), Set.copyOf(left));
    }

    /** The ticket a player's ticket chat messages belong to. */
    public synchronized @NotNull Optional<Long> ticketOf(@NotNull UUID player) {
        return Optional.ofNullable(this.talkingIn.get(player));
    }

    public synchronized boolean isMember(@NotNull UUID player) {
        return this.talkingIn.containsKey(player);
    }

    /** Everyone on the ticket the player talks in, the player included; none when they are on no ticket. */
    public synchronized @NotNull Set<UUID> membersWith(@NotNull UUID player) {
        Long ticketId = this.talkingIn.get(player);
        return ticketId == null ? Set.of() : Set.copyOf(this.members.getOrDefault(ticketId, Set.of()));
    }

    public synchronized @NotNull Set<UUID> membersOf(long ticketId) {
        return Set.copyOf(this.members.getOrDefault(ticketId, Set.of()));
    }
}
