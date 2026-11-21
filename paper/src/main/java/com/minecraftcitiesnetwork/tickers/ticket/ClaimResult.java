package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** What happened when a staff member tried to claim a ticket. */
public sealed interface ClaimResult {

    /**
     * @param suspendedOwn the claimant's own waiting ticket, which was suspended so nobody takes it
     *                     while they are busy; empty when they had none
     */
    record Claimed(@NotNull Ticket ticket, @NotNull Optional<Ticket> suspendedOwn) implements ClaimResult {
    }

    /** Another staff member got there first. */
    record AlreadyClaimed() implements ClaimResult {
    }

    record OwnTicket() implements ClaimResult {
    }

    /** The claimant is already leading a ticket. */
    record AlreadyLeading() implements ClaimResult {
    }

    /** Someone is handling the claimant's own help ticket, so they may not take on others. */
    record OwnTicketHandled() implements ClaimResult {
    }

    /** The ticket is not waiting, and not because someone claimed it: for example it was cancelled. */
    record NotWaiting(@NotNull TicketStage stage) implements ClaimResult {
    }
}
