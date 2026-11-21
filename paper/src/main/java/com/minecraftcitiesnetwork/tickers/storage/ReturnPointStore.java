package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.player.Place;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Where each staff member was before a ticket took them somewhere else. Every method blocks. */
public final class ReturnPointStore {

    private final MariaDatabase database;

    public ReturnPointStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    /**
     * Remembers the place unless one is already remembered: the first move is the one to undo.
     *
     * @return whether it was saved
     */
    public boolean saveIfAbsent(@NotNull UUID staff, @NotNull Place place, @NotNull Instant now) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.returnPointMapper().insertIfAbsent(new ReturnPointEntity(staff, place.server(),
                    place.world(), place.x(), place.y(), place.z(), place.yaw(), place.pitch(),
                    now.truncatedTo(ChronoUnit.SECONDS))) == 1;
        }
    }

    public @NotNull Optional<Place> find(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.returnPointMapper().select(staff).map(row -> new Place(row.server(), row.worldName(),
                    row.x(), row.y(), row.z(), row.yaw(), row.pitch()));
        }
    }

    /** @return whether there was one */
    public boolean clear(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.returnPointMapper().delete(staff) == 1;
        }
    }
}
