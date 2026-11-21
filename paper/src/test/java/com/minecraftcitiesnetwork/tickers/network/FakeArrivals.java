package com.minecraftcitiesnetwork.tickers.network;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Arrivals held in memory, for tests. */
public final class FakeArrivals implements Arrivals {

    public final Map<UUID, Arrival> waiting = new HashMap<>();

    @Override
    public void put(@NotNull UUID mover, @NotNull Arrival arrival) {
        this.waiting.put(mover, arrival);
    }

    @Override
    public @NotNull Optional<Arrival> take(@NotNull UUID mover) {
        return Optional.ofNullable(this.waiting.remove(mover));
    }
}
