package com.minecraftcitiesnetwork.tickers.player;

import org.jetbrains.annotations.NotNull;

/** An exact spot on the network: a server, a world on it, and where a player stood and looked. */
public record Place(@NotNull String server, @NotNull String world, double x, double y, double z, float yaw,
                    float pitch) {
}
