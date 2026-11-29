package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/** What every dialog flow does when something a player asked for in a dialog fails. */
final class DialogFailures {

    private DialogFailures() {
    }

    /**
     * A service has logged its own failure; anything else is logged here. The player only learns
     * that something failed.
     *
     * @return nothing, so that it can end an {@code exceptionally}
     */
    static Void report(@NotNull Logger logger, @NotNull Executor mainThread, @NotNull Player player,
                       @NotNull Supplier<Component> error, @NotNull Throwable thrown) {
        LoggedTasks.logUnlessLogged(logger, "finish what a player asked for in a dialog", thrown);
        mainThread.execute(() -> {
            if (player.isOnline()) {
                player.sendMessage(error.get());
            }
        });
        return null;
    }
}
