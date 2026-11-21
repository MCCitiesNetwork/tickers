package com.minecraftcitiesnetwork.tickers.sweep;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class SweepPlannerTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");

    private final TicketSettings settings = TestSettings.defaults();
    private final UUID owner = UUID.randomUUID();
    private final UUID lead = UUID.randomUUID();

    private @NotNull Ticket ticket(@NotNull TicketStage stage) {
        return new Ticket(7, "help", "question", this.owner, "", "lobby", NOW.minusSeconds(3600), stage,
                Optional.of(this.lead));
    }

    private @NotNull HandledTicket inProgress() {
        return new HandledTicket(ticket(TicketStage.IN_PROGRESS), Optional.empty());
    }

    private @NotNull HandledTicket onHold(@NotNull HoldParty party, @NotNull Instant deadline,
                                          @NotNull Optional<Instant> lastNotice) {
        return new HandledTicket(ticket(TicketStage.ON_HOLD),
                Optional.of(new HoldInfo(party, NOW.minusSeconds(120), deadline, lastNotice)));
    }

    private @NotNull List<SweepAction> plan(@NotNull HandledTicket handled, @NotNull Set<UUID> present,
                                            @NotNull Map<UUID, Instant> awaySince) {
        return SweepPlanner.plan(new SweepInput(List.of(handled), present, awaySince, NOW), this.settings);
    }

    @Test
    void aTicketWhoseOwnerAndLeadAreBothPresentNeedsNothing() {
        Assertions.assertEquals(List.of(), plan(inProgress(), Set.of(this.owner, this.lead), Map.of()));
    }

    @Test
    void aLeadAwayForLessThanTheDebounceIsNotPutOnHold() {
        Assertions.assertEquals(List.of(),
                plan(inProgress(), Set.of(this.owner), Map.of(this.lead, NOW.minusSeconds(14))));
    }

    @Test
    void aLeadAwayForTheWholeDebounceIsHeldWithTheGraceDeadline() {
        Assertions.assertEquals(List.of(new SweepAction.Hold(7, HoldParty.LEAD, NOW.plusSeconds(600))),
                plan(inProgress(), Set.of(this.owner), Map.of(this.lead, NOW.minusSeconds(15))));
    }

    @Test
    void anOwnerAwayPastTheDebounceIsHeldAsTheOwner() {
        Assertions.assertEquals(List.of(new SweepAction.Hold(7, HoldParty.OWNER, NOW.plusSeconds(600))),
                plan(inProgress(), Set.of(this.lead), Map.of(this.owner, NOW.minusSeconds(60))));
    }

    @Test
    void whenBothAreAwayTheLeadsAbsenceIsTheOneRecorded() {
        Assertions.assertEquals(List.of(new SweepAction.Hold(7, HoldParty.LEAD, NOW.plusSeconds(600))),
                plan(inProgress(), Set.of(), Map.of(this.lead, NOW.minusSeconds(60), this.owner, NOW.minusSeconds(60))));
    }

    @Test
    void anAbsentPlayerWithNoRecordedTimeYetIsNotHeld() {
        // The sweeper records "away since" on this pass; the debounce starts counting from now.
        Assertions.assertEquals(List.of(), plan(inProgress(), Set.of(this.owner), Map.of()));
    }

    @Test
    void theAbsentPartyComingBackResumesTheTicket() {
        Assertions.assertEquals(List.of(new SweepAction.Resume(7)),
                plan(onHold(HoldParty.LEAD, NOW.plusSeconds(300), Optional.empty()), Set.of(this.owner, this.lead), Map.of()));
    }

    @Test
    void aTicketHeldForItsOwnerIsNotResumedJustBecauseItsLeadIsPresent() {
        Assertions.assertEquals(List.of(),
                plan(onHold(HoldParty.OWNER, NOW.plusSeconds(300), Optional.of(NOW.minusSeconds(10))), Set.of(this.lead), Map.of()));
    }

    @Test
    void aPassedDeadlineRequeuesAndOneNotYetReachedDoesNot() {
        Assertions.assertEquals(List.of(new SweepAction.Requeue(7)),
                plan(onHold(HoldParty.OWNER, NOW, Optional.of(NOW.minusSeconds(10))), Set.of(this.lead), Map.of()));
        Assertions.assertEquals(List.of(),
                plan(onHold(HoldParty.OWNER, NOW.plusSeconds(1), Optional.of(NOW.minusSeconds(10))), Set.of(this.lead), Map.of()));
    }

    @Test
    void aReminderIsDueANoticeIntervalAfterTheLastOneOrAfterTheHoldBegan() {
        Assertions.assertEquals(List.of(new SweepAction.HoldNotice(7)),
                plan(onHold(HoldParty.OWNER, NOW.plusSeconds(300), Optional.of(NOW.minusSeconds(60))), Set.of(this.lead), Map.of()));
        // No reminder yet, and the hold began 120 seconds ago: one is due.
        Assertions.assertEquals(List.of(new SweepAction.HoldNotice(7)),
                plan(onHold(HoldParty.OWNER, NOW.plusSeconds(300), Optional.empty()), Set.of(this.lead), Map.of()));
        Assertions.assertEquals(List.of(),
                plan(onHold(HoldParty.OWNER, NOW.plusSeconds(300), Optional.of(NOW.minusSeconds(59))), Set.of(this.lead), Map.of()));
    }
}
