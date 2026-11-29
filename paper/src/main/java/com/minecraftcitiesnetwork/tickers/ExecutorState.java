package com.minecraftcitiesnetwork.tickers;

import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import org.jetbrains.annotations.NotNull;

/**
 * Every executor the plugin uses, so shutdown knows which pools to stop.
 *
 * @param dbExec    blocking database and Redis commands
 * @param redisExec the one thread that holds the Redis subscription
 * @param presenceExec the one thread that writes who is on this server; its own, so that a slow
 *                     database cannot delay a join's write until the player reads as away
 */
public record ExecutorState(@NotNull Executor mainThreadExec, @NotNull ExecutorService dbExec,
                            @NotNull ExecutorService redisExec, @NotNull ExecutorService presenceExec) {
}
