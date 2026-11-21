package com.minecraftcitiesnetwork.tickers.fireworks;

import java.util.Collection;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** Shows a firework to some players, with none of the packet library's types. Main thread only. */
public interface FireworkShow {

    /**
     * Shows a rocket at a place to the given players.
     *
     * @return what to run once it has flown, to make it explode and disappear for those players
     */
    @NotNull Runnable launch(@NotNull Location at, @NotNull Collection<Player> viewers,
                             @NotNull FireworkSettings settings);
}
