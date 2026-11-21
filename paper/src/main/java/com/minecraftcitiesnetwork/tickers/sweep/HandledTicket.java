package com.minecraftcitiesnetwork.tickers.sweep;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** A ticket someone is handling: in progress, or on hold with the hold's details. */
public record HandledTicket(@NotNull Ticket ticket, @NotNull Optional<HoldInfo> hold) {
}
