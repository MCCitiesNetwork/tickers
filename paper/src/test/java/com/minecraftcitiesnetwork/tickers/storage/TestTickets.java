package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Inserts tickets with sensible defaults, for storage tests. */
final class TestTickets {

    private TestTickets() {
    }

    static long insertWaiting(@NotNull SqlSessionWrapper session, @NotNull UUID owner, @NotNull String type) {
        return insertWaiting(session, owner, type, Instant.parse("2026-11-21T10:00:00Z"));
    }

    static long insertWaiting(@NotNull SqlSessionWrapper session, @NotNull UUID owner, @NotNull String type,
                              @NotNull Instant openedTime) {
        IdHolder holder = new IdHolder();
        session.ticketMapper().insert(new TicketEntity(0, type, "question", owner, "help me", "lobby", openedTime,
                null, "WAITING"), holder);
        return holder.id;
    }
}
