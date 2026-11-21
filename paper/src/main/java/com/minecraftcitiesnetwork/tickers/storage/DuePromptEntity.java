package com.minecraftcitiesnetwork.tickers.storage;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** A ticket whose owner is due to be asked for their rating. */
record DuePromptEntity(long ticketId, @NotNull UUID ownerUuid) {
}
