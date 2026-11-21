package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketEventMessageTest {

    @Test
    void aMessageWithEveryFieldSetSurvivesARoundTrip() {
        Ticket ticket = new Ticket(42, "report", "report", UUID.randomUUID(), "line one\nline \"two\"", "survival",
                Instant.parse("2026-11-21T10:00:00Z"), TicketStage.IN_PROGRESS, Optional.of(UUID.randomUUID()));
        TicketEventMessage message = new TicketEventMessage(TicketEventType.REJECTED, "lobby", ticket,
                Optional.of(UUID.randomUUID()), Optional.of("Alex"), 5, Map.of("reason", "Duplicate <ticket>"));

        Assertions.assertEquals(message, TicketEventMessage.fromJson(message.toJson()));
    }

    @Test
    void aMessageWithNoActorNoLeadAndNoDataSurvivesARoundTrip() {
        TicketEventMessage message = new TicketEventMessage(TicketEventType.CANCELLED, "lobby",
                TestEvents.waitingTicket(UUID.randomUUID()), Optional.empty(), Optional.empty(), 0, Map.of());

        Assertions.assertEquals(message, TicketEventMessage.fromJson(message.toJson()));
    }
}
