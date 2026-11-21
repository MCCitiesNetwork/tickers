package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Ready-made event messages for tests. */
public final class TestEvents {

    private TestEvents() {
    }

    public static @NotNull Ticket waitingTicket(@NotNull UUID owner) {
        return new Ticket(7, "help", "question", owner, "help me", "lobby", Instant.parse("2026-11-21T10:00:00Z"),
                TicketStage.WAITING, Optional.empty());
    }

    public static @NotNull TicketEventMessage opened(@NotNull String origin, @NotNull UUID owner) {
        return new TicketEventMessage(TicketEventType.OPENED, origin, waitingTicket(owner), Optional.of(owner),
                Optional.of("Steve"), 3, Map.of());
    }
}
