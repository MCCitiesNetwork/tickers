package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class EventEffectsTest {

    private final UUID staff = UUID.randomUUID();
    private final RecordingLog log = new RecordingLog();
    private final List<String> done = new ArrayList<>();
    /** What the database says the staff member is handling now. */
    private CompletableFuture<Optional<Ticket>> handlingNow = CompletableFuture.completedFuture(Optional.empty());
    private final EventEffects effects = new EventEffects(player -> this.handlingNow, Runnable::run,
            (player, ticket) -> this.done.add("start " + ticket.id()), player -> this.done.add("stop"),
            this.log.logger());

    private @NotNull Ticket ticket(long id) {
        return new Ticket(id, "help", "question", UUID.randomUUID(), "help me", "lobby", Instant.EPOCH,
                TicketStage.IN_PROGRESS, Optional.of(this.staff));
    }

    @Test
    void aStaffMemberHandedATicketGetsTheirEffects() {
        this.handlingNow = CompletableFuture.completedFuture(Optional.of(ticket(7)));

        this.effects.started(this.staff, ticket(7));

        Assertions.assertEquals(List.of("start 7"), this.done);
    }

    @Test
    void aHandOverThatArrivesAfterTheTicketHasFinishedStartsNothing() {
        // The transfer's event reached this server after the close that followed it.
        this.handlingNow = CompletableFuture.completedFuture(Optional.empty());

        this.effects.started(this.staff, ticket(7));

        Assertions.assertTrue(this.done.isEmpty());
    }

    @Test
    void aHandOverOfATicketTheyNoLongerHaveStartsNothingForIt() {
        this.handlingNow = CompletableFuture.completedFuture(Optional.of(ticket(9)));

        this.effects.started(this.staff, ticket(7));

        Assertions.assertTrue(this.done.isEmpty());
    }

    @Test
    void aStaffMemberReleasedFromTheirOnlyTicketLosesTheirEffects() {
        this.effects.ended(this.staff);

        Assertions.assertEquals(List.of("stop"), this.done);
    }

    @Test
    void aReleaseThatArrivesAfterTheyHaveTakenAnotherTicketLeavesTheirEffectsAlone() {
        this.handlingNow = CompletableFuture.completedFuture(Optional.of(ticket(9)));

        this.effects.ended(this.staff);

        Assertions.assertTrue(this.done.isEmpty());
    }

    @Test
    void whenTheDatabaseCannotSayEffectsAreEndedButNotStarted() {
        this.handlingNow = CompletableFuture.failedFuture(new IllegalStateException("database down"));

        // Starting on a guess could leave them invulnerable for a ticket that has finished, with
        // nothing coming later to undo it. Ending on a guess only takes away what a claim gives back.
        this.effects.started(this.staff, ticket(7));
        this.effects.ended(this.staff);

        Assertions.assertEquals(List.of("stop"), this.done);
    }

    @Test
    void effectsThatCannotBeAppliedAreLogged() {
        IllegalStateException broken = new IllegalStateException("player object in a bad state");
        EventEffects failing = new EventEffects(player -> this.handlingNow, Runnable::run, (player, ticket) -> { },
                player -> {
                    throw broken;
                }, this.log.logger());

        failing.ended(this.staff);

        Assertions.assertSame(broken, this.log.records().getFirst().getThrown());
    }

    @Test
    void whatASecondEventSaysIsNotReadUntilTheFirstHasBeenActedOn() {
        // The reads run side by side on a pool. Left to race, a hand-over that read "still theirs"
        // could be acted on after the release that followed it, and leave effects on for good.
        List<CompletableFuture<Optional<Ticket>>> reads = new ArrayList<>();
        EventEffects racing = new EventEffects(player -> {
            CompletableFuture<Optional<Ticket>> read = new CompletableFuture<>();
            reads.add(read);
            return read;
        }, Runnable::run, (player, ticket) -> this.done.add("start " + ticket.id()),
                player -> this.done.add("stop"), this.log.logger());

        racing.started(this.staff, ticket(7));
        racing.ended(this.staff);
        Assertions.assertEquals(1, reads.size());
        reads.get(0).complete(Optional.of(ticket(7)));
        Assertions.assertEquals(List.of("start 7"), this.done);
        Assertions.assertEquals(2, reads.size());
        reads.get(1).complete(Optional.empty());

        Assertions.assertEquals(List.of("start 7", "stop"), this.done);
        Assertions.assertEquals(0, racing.waiting());
    }

    @Test
    void aStaffMemberWhoJoinsIsToldWhetherTheyAreHandlingATicketInTurnWithTheirEvents() {
        List<CompletableFuture<Optional<Ticket>>> reads = new ArrayList<>();
        EventEffects racing = new EventEffects(player -> {
            CompletableFuture<Optional<Ticket>> read = new CompletableFuture<>();
            reads.add(read);
            return read;
        }, Runnable::run, (player, ticket) -> this.done.add("start " + ticket.id()),
                player -> this.done.add("stop"), this.log.logger());

        // They join mid-ticket, and the ticket is closed before the join's read is back.
        racing.joined(this.staff, handling -> this.done.add("joined, handling: " + handling));
        racing.ended(this.staff);
        reads.get(0).complete(Optional.of(ticket(7)));
        reads.get(1).complete(Optional.empty());

        // The other way round they would be left invulnerable with no ticket.
        Assertions.assertEquals(List.of("joined, handling: true", "stop"), this.done);
    }

    @Test
    void whenTheDatabaseCannotSayAJoiningStaffMemberCountsAsHandlingNothing() {
        this.handlingNow = CompletableFuture.failedFuture(new IllegalStateException("database down"));

        // Left as they are, someone saved invulnerable by a server that crashed would stay so for
        // the whole visit, though their ticket may have finished. As when ending, their next ticket
        // gives back what is taken away on a guess.
        this.effects.joined(this.staff, handling -> this.done.add("joined, handling: " + handling));

        Assertions.assertEquals(List.of("joined, handling: false"), this.done);
    }

    @Test
    void oneStaffMembersEventsDoNotWaitForAnothers() {
        List<CompletableFuture<Optional<Ticket>>> reads = new ArrayList<>();
        EventEffects racing = new EventEffects(player -> {
            CompletableFuture<Optional<Ticket>> read = new CompletableFuture<>();
            reads.add(read);
            return read;
        }, Runnable::run, (player, ticket) -> this.done.add("start " + ticket.id()),
                player -> this.done.add("stop"), this.log.logger());

        racing.ended(this.staff);
        racing.ended(UUID.randomUUID());

        Assertions.assertEquals(2, reads.size());
    }

    @Test
    void aReadThatThrowsOutrightDoesNotHoldUpWhatComesAfter() {
        List<String> asked = new ArrayList<>();
        EventEffects throwing = new EventEffects(player -> {
            asked.add("read");
            if (asked.size() == 1) {
                throw new IllegalStateException("pool shut down");
            }
            return CompletableFuture.completedFuture(Optional.empty());
        }, Runnable::run, (player, ticket) -> this.done.add("start " + ticket.id()),
                player -> this.done.add("stop"), this.log.logger());

        throwing.started(this.staff, ticket(7));
        throwing.ended(this.staff);

        Assertions.assertEquals(List.of("stop"), this.done);
        Assertions.assertEquals(0, throwing.waiting());
    }
}
