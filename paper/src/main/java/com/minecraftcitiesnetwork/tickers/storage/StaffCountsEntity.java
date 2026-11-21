package com.minecraftcitiesnetwork.tickers.storage;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** How many tickets a staff member resolved and rejected since their last stats reset. */
record StaffCountsEntity(@NotNull UUID staffUuid, int resolved, int rejected) {
}
