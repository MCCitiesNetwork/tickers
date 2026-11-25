package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/** Who is on a ticket's chat right now and what they are called, from the plugin, so every server agrees. */
public interface MemberLookups {

    /** Empty when nobody is handling the ticket. */
    @NotNull CompletableFuture<Optional<TicketMembers>> ofTicket(long ticketId);

    /** The members of the ticket a player is part of; empty when they are part of none being handled. */
    @NotNull CompletableFuture<Optional<TicketMembers>> ofPlayer(@NotNull UUID player);

    /**
     * Players' current names, as the plugin knows them. Not asked of this server: a member may be
     * on another one, and a server finds the name of a player it does not have by reading a file.
     */
    @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(@NotNull Collection<UUID> players);
}
