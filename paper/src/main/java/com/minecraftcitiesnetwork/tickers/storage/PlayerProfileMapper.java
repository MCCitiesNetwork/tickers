package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the PlayerProfile table: one row per player who has ever joined. */
public interface PlayerProfileMapper {

    void upsert(@NotNull PlayerProfileEntity profile);

    @NotNull Optional<PlayerProfileEntity> selectByNameLower(@NotNull String nameLower);

    /** Profiles of the given players; players never seen are simply absent. Must not be called with an empty collection. */
    @NotNull List<PlayerProfileEntity> selectByUuids(@NotNull Collection<UUID> uuids);

    /** Everyone who was staff when last seen, and was last seen on the given server. */
    @NotNull List<PlayerProfileEntity> selectStaffByLastServer(@NotNull String lastServer);
}
