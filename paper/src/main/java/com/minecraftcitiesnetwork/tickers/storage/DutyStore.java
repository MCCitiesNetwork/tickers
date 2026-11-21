package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Who is off duty, and until when. Staff with no entry are on duty. Every method blocks. */
public final class DutyStore {

    private final MariaDatabase database;

    public DutyStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    /** Takes a staff member off duty until the given time, replacing any earlier time. */
    public void goOff(@NotNull UUID staff, @NotNull Instant until) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            session.staffDutyMapper().upsert(staff, until);
        }
    }

    /** @return whether they were off duty */
    public boolean goOn(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.staffDutyMapper().delete(staff) == 1;
        }
    }

    public @NotNull Optional<Instant> offUntil(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.staffDutyMapper().selectOffUntil(staff);
        }
    }

    /** Everyone off duty and until when, soonest back first. */
    public @NotNull Map<UUID, Instant> all() {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            Map<UUID, Instant> off = new LinkedHashMap<>();
            session.staffDutyMapper().selectAll().forEach(row -> off.put(row.staffUuid(), row.offUntil()));
            return off;
        }
    }

    /** Staff whose time off duty has run out. */
    public @NotNull List<UUID> expired(@NotNull Instant now) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.staffDutyMapper().selectExpired(now);
        }
    }

    /**
     * Puts a staff member back on duty only if their time has run out.
     *
     * @return whether this call did it, so this server announces it
     */
    public boolean endIfExpired(@NotNull UUID staff, @NotNull Instant now) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.staffDutyMapper().deleteIfExpired(staff, now) == 1;
        }
    }
}
