package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** What happened when a staff member tried to join a ticket as a helper. */
public sealed interface JoinResult {

    /** @param suspendedOwn the helper's own waiting ticket, which was suspended for them */
    record Joined(@NotNull Ticket ticket, @NotNull Optional<Ticket> suspendedOwn) implements JoinResult {
    }

    /** They are not a mentor of the ticket's lead, and may not join just any ticket. */
    record NotMentor() implements JoinResult {
    }

    /** Nobody may handle their own ticket. */
    record OwnTicket() implements JoinResult {
    }

    /** They are already its lead or one of its helpers. */
    record AlreadyOnTicket() implements JoinResult {
    }

    /** Their own ticket is being handled, so they take on nothing until it is finished. */
    record OwnTicketHandled() implements JoinResult {
    }

    /** Nobody is handling the ticket, so there is nobody to help. */
    record NoActiveTicket() implements JoinResult {
    }
}
