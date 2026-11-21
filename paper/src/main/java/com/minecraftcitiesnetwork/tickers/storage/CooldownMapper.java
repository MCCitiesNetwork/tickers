package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the Cooldown table. The kind is a ticket type id. */
public interface CooldownMapper {

    @NotNull Optional<Instant> selectExpiry(@NotNull UUID playerUuid, @NotNull String kind);

    void upsert(@NotNull UUID playerUuid, @NotNull String kind, @NotNull Instant expiresTime);
}
