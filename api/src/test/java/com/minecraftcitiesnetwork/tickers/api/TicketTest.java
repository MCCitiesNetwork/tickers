package com.minecraftcitiesnetwork.tickers.api;

import com.minecraftcitiesnetwork.tickers.api.event.TicketOpenedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRejectedEvent;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketTest {

    private static final Ticket WAITING = new Ticket(1, "help", "question", UUID.randomUUID(), "", "lobby",
            Instant.EPOCH, TicketStage.WAITING, Optional.empty());

    @Test
    void aWaitingTicketHasNoLeadAndIsOpen() {
        Assertions.assertTrue(WAITING.lead().isEmpty());
        Assertions.assertTrue(WAITING.stage().isOpen());
    }

    @Test
    void onlyAFinishedTicketIsNotOpen() {
        for (TicketStage stage : TicketStage.values()) {
            Assertions.assertEquals(stage != TicketStage.FINISHED, stage.isOpen(), stage.name());
        }
    }

    @Test
    void anEventCarriesItsTicketActorAndOrigin() {
        UUID actor = UUID.randomUUID();
        TicketOpenedEvent event = new TicketOpenedEvent(WAITING, Optional.of(actor), true);

        Assertions.assertEquals(WAITING, event.ticket());
        Assertions.assertEquals(Optional.of(actor), event.actor());
        Assertions.assertTrue(event.isLocalOrigin());
        Assertions.assertSame(TicketOpenedEvent.getHandlerList(), event.getHandlers());
    }

    @Test
    void aRejectedEventCarriesItsReason() {
        TicketRejectedEvent event = new TicketRejectedEvent(WAITING, Optional.empty(), false, "Duplicate ticket");

        Assertions.assertEquals("Duplicate ticket", event.reason());
        Assertions.assertFalse(event.isLocalOrigin());
    }
}
