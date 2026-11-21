package com.minecraftcitiesnetwork.tickers.api;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketStagesTest {

    @Test
    void thereIsNoFeedbackStageAndAResolvedTicketIsSimplyFinished() {
        Assertions.assertEquals(List.of(TicketStage.WAITING, TicketStage.SUSPENDED, TicketStage.IN_PROGRESS,
                TicketStage.ON_HOLD, TicketStage.FINISHED), List.of(TicketStage.values()));
        Assertions.assertEquals(List.of(TicketOutcome.RESOLVED, TicketOutcome.CANCELLED, TicketOutcome.REJECTED,
                TicketOutcome.DROPPED, TicketOutcome.REMOVED), List.of(TicketOutcome.values()));
    }
}
