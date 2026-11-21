package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.collab.MentorshipEntry;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Who mentors whom. A mentor may join their mentee's tickets as a helper. Every method blocks. */
public final class MentorStore {

    private final MariaDatabase database;

    public MentorStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    /**
     * @param by who set it up; null for the console
     * @return whether it was added; false when it already existed
     */
    public boolean add(@NotNull UUID mentor, @NotNull UUID mentee, @Nullable UUID by, @NotNull Instant now) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.mentorshipMapper().insertIfAbsent(new MentorshipEntity(mentor, mentee, by,
                    now.truncatedTo(ChronoUnit.SECONDS))) == 1;
        }
    }

    /** @return whether there was one to remove */
    public boolean remove(@NotNull UUID mentor, @NotNull UUID mentee) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.mentorshipMapper().delete(mentor, mentee) == 1;
        }
    }

    /** Every mentorship, oldest first. */
    public @NotNull List<MentorshipEntry> all() {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.mentorshipMapper().selectAll().stream()
                    .map(row -> new MentorshipEntry(row.mentorUuid(), row.menteeUuid())).toList();
        }
    }
}
