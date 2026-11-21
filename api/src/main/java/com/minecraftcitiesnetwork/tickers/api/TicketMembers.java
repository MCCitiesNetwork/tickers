package com.minecraftcitiesnetwork.tickers.api;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Everyone on a ticket that is being handled: its owner, its lead and its helpers. */
public record TicketMembers(long ticketId, @NotNull UUID owner, @NotNull UUID lead, @NotNull Set<UUID> helpers) {

    public TicketMembers {
        helpers = Set.copyOf(helpers);
    }

    public @NotNull Set<UUID> all() {
        Set<UUID> all = new HashSet<>(this.helpers);
        all.add(this.owner);
        all.add(this.lead);
        return Set.copyOf(all);
    }
}
