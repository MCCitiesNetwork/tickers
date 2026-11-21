package com.minecraftcitiesnetwork.tickers.type;

import com.minecraftcitiesnetwork.tickers.storage.SqlSessionWrapper;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/**
 * A kind of ticket with its own fields and opening rules. Every type shares one lifecycle: a type
 * adds data and decides what may be opened, nothing more.
 *
 * <p>Sealed on purpose. Code that handles every type is an exhaustive {@code switch}, so adding
 * a type fails to compile wherever it is not handled yet.
 *
 * @param <D> the type's own details
 */
public sealed interface TicketType<D> permits HelpType, ReportType {

    /** A stable lower-case id, stored on the ticket and used as the cooldown kind. */
    @NotNull String id();

    /** The inputs of this type's open dialog, in order. */
    @NotNull List<TypeField> fields(boolean descriptionRequired);

    @NotNull Validation<D> validate(@NotNull OpenRequest request);

    /**
     * The key that may be held by only one open ticket at a time; empty for no limit. It is
     * written once, when the ticket is created.
     */
    @NotNull Optional<String> limitKey(@NotNull UUID owner, @NotNull D details);

    /** The message shown when the limit key is already held. */
    @NotNull String alreadyOpenKey();

    /** Stores the details in the caller's transaction, straight after the ticket itself. */
    void insertDetails(@NotNull SqlSessionWrapper session, long ticketId, @NotNull D details);

    @NotNull Optional<D> loadDetails(@NotNull SqlSessionWrapper session, long ticketId);

    /**
     * What every server needs to know about the details to show the ticket's "opened" alert,
     * carried with the event so no server has to query for it.
     */
    @NotNull Map<String, String> eventData(@NotNull D details);
}
