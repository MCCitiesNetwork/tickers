package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Reads and writes player profiles. Every method blocks: call it from the database executor. */
public final class ProfileStore {

    private final MariaDatabase database;

    public ProfileStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    /** Records a player as seen now, replacing whatever was known about them. */
    public void upsert(@NotNull Profile profile) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            session.playerProfileMapper().upsert(new PlayerProfileEntity(profile.uuid(), profile.name(),
                    profile.name().toLowerCase(Locale.ROOT), profile.lastServer(), profile.lastSeenTime(),
                    profile.staff(), profile.tier().orElse(null)));
        }
    }

    /** The player currently using this name, compared without regard to case. */
    public @NotNull Optional<Profile> byName(@NotNull String name) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.playerProfileMapper().selectByNameLower(name.toLowerCase(Locale.ROOT))
                    .map(ProfileStore::toProfile);
        }
    }

    /** The profiles of these players. Players never seen are simply absent. */
    public @NotNull List<Profile> byUuids(@NotNull Collection<UUID> uuids) {
        if (uuids.isEmpty()) {
            return List.of();
        }
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.playerProfileMapper().selectByUuids(uuids).stream().map(ProfileStore::toProfile).toList();
        }
    }

    /** Everyone who was staff when last seen, and was last seen on the given server. */
    public @NotNull List<Profile> staffLastOn(@NotNull String server) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.playerProfileMapper().selectStaffByLastServer(server).stream()
                    .map(ProfileStore::toProfile).toList();
        }
    }

    private static @NotNull Profile toProfile(@NotNull PlayerProfileEntity entity) {
        return new Profile(entity.playerUuid(), entity.name(), entity.lastServer(), entity.lastSeenTime(),
                entity.isStaff(), Optional.ofNullable(entity.staffTier()));
    }
}
