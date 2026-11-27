package com.minecraftcitiesnetwork.tickers.network;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Arrivals held in memory, for tests. */
public final class FakeArrivals implements Arrivals {

    public final Map<UUID, Arrival> waiting = new HashMap<>();

    /** False while Redis cannot be reached. */
    public boolean reachable = true;
    /** Runs before each use, for a test to make Redis refuse a command. */
    public Runnable beforeUse = () -> { };

    @Override
    public boolean put(@NotNull UUID mover, @NotNull Arrival arrival) {
        this.beforeUse.run();
        if (this.reachable) {
            this.waiting.put(mover, arrival);
        }
        return this.reachable;
    }

    @Override
    public @NotNull Optional<Arrival> take(@NotNull UUID mover) {
        this.beforeUse.run();
        return Optional.ofNullable(this.waiting.remove(mover));
    }

    @Override
    public void remove(@NotNull UUID mover) {
        if (this.reachable) {
            this.waiting.remove(mover);
        }
    }
}
