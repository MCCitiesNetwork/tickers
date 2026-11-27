package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** What happened when a lead tried to hand their ticket to another staff member. */
public sealed interface TransferResult {

    /** @param suspendedOwn the new lead's own waiting ticket, which was suspended for them */
    record Transferred(@NotNull Ticket ticket, @NotNull UUID from, @NotNull UUID to,
                       @NotNull Optional<Ticket> suspendedOwn) implements TransferResult {
    }

    /** The sender is not leading a ticket, or stopped leading it a moment ago. */
    record NotLeading() implements TransferResult {
    }

    /** Nobody may handle their own ticket. */
    record TargetIsOwner() implements TransferResult {
    }

    /** The target is already leading a ticket. */
    record TargetBusy() implements TransferResult {
    }

    /** The target's own ticket is being handled, so they take on nothing until it is finished. */
    record TargetOwnTicketHandled() implements TransferResult {
    }

    /** The target is not on the network. */
    record TargetOffline() implements TransferResult {
    }

    record TargetOffDuty() implements TransferResult {
    }

    /** The target is online but is not staff. */
    record NotStaff() implements TransferResult {
    }

    /** Nothing says whether the target is online or staff, so the ticket stays where it is. */
    record Unavailable() implements TransferResult {
    }
}
