package com.minecraftcitiesnetwork.tickers.network;

import java.time.Instant;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import redis.clients.jedis.params.SetParams;

/**
 * Remembers, for the whole network, when a player was first seen to be away. Every server sweeps
 * for absent players, and they must agree on how long someone has been gone, or two servers
 * would put the same ticket on hold at different moments.
 *
 * <p>Calls throw when Redis is unreachable. The sweeper only runs while it is reachable.
 */
public final class AwayTracker {

    private static final String PREFIX = "tickers:away:";
    /** Long enough to outlast any grace period; the key is cleared as soon as the player is back. */
    private static final long EXPIRY_SECONDS = 86_400;

    private final RedisConnection redis;

    public AwayTracker(@NotNull RedisConnection redis) {
        this.redis = redis;
    }

    /** When the player was first seen away. The first server to ask records {@code now}; the rest read it. */
    public @NotNull Instant awaySince(@NotNull UUID player, @NotNull Instant now) {
        String key = PREFIX + player;
        this.redis.client().set(key, now.toString(), SetParams.setParams().nx().ex(EXPIRY_SECONDS));
        String recorded = this.redis.client().get(key);
        // The key can only be missing if it expired between the two commands.
        return recorded == null ? now : Instant.parse(recorded);
    }

    /** Forgets the player's absence, because they are present again. */
    public void clear(@NotNull UUID player) {
        this.redis.client().del(PREFIX + player);
    }
}
