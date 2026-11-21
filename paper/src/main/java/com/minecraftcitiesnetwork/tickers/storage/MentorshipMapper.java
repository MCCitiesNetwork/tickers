package com.minecraftcitiesnetwork.tickers.storage;

import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the Mentorship table: who may join whose tickets. */
public interface MentorshipMapper {

    /** @return 1 when it was added, 0 when it already existed */
    int insertIfAbsent(@NotNull MentorshipEntity mentorship);

    int delete(@NotNull UUID mentorUuid, @NotNull UUID menteeUuid);

    /** One direction only: a mentee is not their mentor's mentor. */
    boolean isMentorOf(@NotNull UUID mentorUuid, @NotNull UUID menteeUuid);

    @NotNull List<MentorshipEntity> selectAll();
}
