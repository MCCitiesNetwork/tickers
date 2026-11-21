package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** A Mentorship row: the mentor may join the mentee's tickets. createdByUuid is null for the console. */
record MentorshipEntity(@NotNull UUID mentorUuid, @NotNull UUID menteeUuid, @Nullable UUID createdByUuid,
                        @NotNull Instant createdTime) {
}
