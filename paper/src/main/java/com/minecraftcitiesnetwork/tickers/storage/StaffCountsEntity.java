package com.minecraftcitiesnetwork.tickers.storage;

import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** One staff member's rated tickets since their last stats reset. */
record StaffCountsEntity(@NotNull UUID staffUuid, int up, int down) {
}
