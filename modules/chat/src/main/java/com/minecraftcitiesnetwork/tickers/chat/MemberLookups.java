package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/** Who is on a ticket's chat right now, read from the database, so the answer is the same on every server. */
public interface MemberLookups {

    /** Empty when nobody is handling the ticket. */
    @NotNull CompletableFuture<Optional<TicketMembers>> ofTicket(long ticketId);

    /** The members of the ticket a player is part of; empty when they are part of none being handled. */
    @NotNull CompletableFuture<Optional<TicketMembers>> ofPlayer(@NotNull UUID player);
}
