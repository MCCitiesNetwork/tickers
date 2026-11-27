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
            return session.returnPointMapper().select(staff).map(ReturnPointStore::place);
        }
    }

    private static @NotNull Place place(@NotNull ReturnPointEntity row) {
        return new Place(row.server(), row.worldName(), row.x(), row.y(), row.z(), row.yaw(), row.pitch());
    }

    /**
     * Whether this place is the one saved right now. A staff member sent back to a place may never
     * arrive, and may have had it forgotten, or a newer one saved, by the time they do.
     */
    public boolean isStill(@NotNull UUID staff, @NotNull Place place) {
        return find(staff).filter(place::equals).isPresent();
    }

    /**
     * Forgets the place only if it is still the one saved. A staff member sent back to a place may
     * never arrive, and may have a newer one saved for a later ticket by the time they do.
     *
     * @return whether it was forgotten
     */
    public boolean clearIfStill(@NotNull UUID staff, @NotNull Place place) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            // Read and deleted in one transaction, with the row held, so that a newer place cannot
            // be saved in between and deleted in this one's stead.
            boolean still = session.returnPointMapper().selectForUpdate(staff).map(ReturnPointStore::place)
                    .filter(place::equals).isPresent();
            if (still) {
                session.returnPointMapper().delete(staff);
            }
            session.session().commit();
            return still;
        }
    }

    /** @return whether there was one */
    public boolean clear(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.returnPointMapper().delete(staff) == 1;
        }
    }
}
