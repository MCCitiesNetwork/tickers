package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the ChatReturn table: the channel a player was in before ticket chat. */
public interface ChatReturnMapper {

    /** @return 1 when it was saved, 0 when one was already saved */
    int insertIfAbsent(@NotNull UUID playerUuid, @NotNull String previousChannel);

    @NotNull Optional<String> select(@NotNull UUID playerUuid);

    int delete(@NotNull UUID playerUuid);
}
