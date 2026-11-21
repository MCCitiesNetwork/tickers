package com.minecraftcitiesnetwork.tickers.type;

import org.jetbrains.annotations.NotNull;

/** The result of a ticket type checking an open request. */
public sealed interface Validation<D> permits Validation.Valid, Validation.Invalid {

    /**
     * @param details     the type's own details, ready to store
     * @param description the cleaned description to store on the ticket
     */
    record Valid<D>(@NotNull D details, @NotNull String description) implements Validation<D> {
    }

    /** @param messageKey the message telling the player what to fix */
    record Invalid<D>(@NotNull String messageKey) implements Validation<D> {
    }
}
