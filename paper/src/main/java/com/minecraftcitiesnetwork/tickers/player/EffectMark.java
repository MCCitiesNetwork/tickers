package com.minecraftcitiesnetwork.tickers.player;

import org.jetbrains.annotations.NotNull;

/**
 * A note kept on a player that a staff effect was switched on for them by this plugin, so that it
 * undoes only what it did. It is saved with the player, on the server it was made on, like the
 * effect itself.
 */
public enum EffectMark {

    INVULNERABLE("made_invulnerable"),
    FLIGHT("granted_flight");

    private final String key;

    EffectMark(@NotNull String key) {
        this.key = key;
    }

    /** The name it is saved under. Changing one orphans the marks already saved. */
    public @NotNull String key() {
        return this.key;
    }
}
