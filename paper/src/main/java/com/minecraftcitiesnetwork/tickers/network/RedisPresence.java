package com.minecraftcitiesnetwork.tickers.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import redis.clients.jedis.exceptions.JedisException;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.params.SetParams;
import redis.clients.jedis.resps.ScanResult;

/**
 * Presence kept in Redis: one key per online player, refreshed by the server they are on and
 * left to expire if that server dies. A failed command reads as "nobody is present".
 */
public final class RedisPresence implements Presence {

    public static final int DEFAULT_TTL_SECONDS = 60;
    /**
     * How long Redis must have been connected before absence is trusted. It covers the slowest
     * server's reconnect (retried at most every 30 seconds) plus its next heartbeat (20 seconds).
     */
    public static final Duration DEFAULT_SETTLE = Duration.ofSeconds(60);

    private static final String PREFIX = "tickers:presence:";
    private static final int SCAN_COUNT = 200;

    private final RedisConnection redis;
    private final int ttlSeconds;
    private final Duration settle;

    public RedisPresence(@NotNull RedisConnection redis, int ttlSeconds) {
        this(redis, ttlSeconds, DEFAULT_SETTLE);
    }

    public RedisPresence(@NotNull RedisConnection redis, int ttlSeconds, @NotNull Duration settle) {
        this.redis = redis;
        this.ttlSeconds = ttlSeconds;
        this.settle = settle;
    }

    @Override
    public @NotNull Optional<PresenceEntry> of(@NotNull UUID player) {
        try {
            return Optional.ofNullable(this.redis.client().get(PREFIX + player)).map(RedisPresence::fromJson);
        } catch (JedisException ex) {
            return Optional.empty();
        }
    }

    @Override
    public @NotNull Map<UUID, PresenceEntry> ofAll(@NotNull Collection<UUID> players) {
        if (players.isEmpty()) {
            return Map.of();
        }
        List<UUID> ordered = List.copyOf(players);
        String[] keys = ordered.stream().map(player -> PREFIX + player).toArray(String[]::new);
        try {
            List<String> values = this.redis.client().mget(keys);
            Map<UUID, PresenceEntry> present = new HashMap<>();
            for (int index = 0; index < ordered.size(); index++) {
                @Nullable String value = values.get(index);
                if (value != null) {
                    present.put(ordered.get(index), fromJson(value));
                }
            }
            return Map.copyOf(present);
        } catch (JedisException ex) {
            return Map.of();
        }
    }

    @Override
    public @NotNull Map<UUID, PresenceEntry> all() {
        try {
            List<String> keys = new ArrayList<>();
            ScanParams params = new ScanParams().match(PREFIX + "*").count(SCAN_COUNT);
            String cursor = ScanParams.SCAN_POINTER_START;
            do {
                ScanResult<String> page = this.redis.client().scan(cursor, params);
                keys.addAll(page.getResult());
                cursor = page.getCursor();
            } while (!ScanParams.SCAN_POINTER_START.equals(cursor));
            List<UUID> players = keys.stream().map(key -> UUID.fromString(key.substring(PREFIX.length()))).toList();
            return ofAll(players);
        } catch (JedisException ex) {
            return Map.of();
        }
    }

    @Override
    public boolean anyStaffOnDuty() {
        return all().values().stream().anyMatch(entry -> entry.staff() && entry.onDuty());
    }

    @Override
    public void touch(@NotNull UUID player, @NotNull PresenceEntry entry) {
        try {
            this.redis.client().set(PREFIX + player, toJson(entry), SetParams.setParams().ex(this.ttlSeconds));
        } catch (JedisException ex) {
            // The subscription loop already reports the outage; presence simply lapses.
        }
    }

    @Override
    public void remove(@NotNull UUID player) {
        try {
            this.redis.client().del(PREFIX + player);
        } catch (JedisException ex) {
            // The key expires by itself within its time-to-live.
        }
    }

    @Override
    public boolean healthy() {
        return this.redis.healthy();
    }

    @Override
    public boolean settled() {
        return this.redis.healthyFor().map(connected -> connected.compareTo(this.settle) >= 0).orElse(false);
    }

    private static @NotNull String toJson(@NotNull PresenceEntry entry) {
        JsonObject json = new JsonObject();
        json.addProperty("server", entry.server());
        json.addProperty("staff", entry.staff());
        entry.tier().ifPresent(tier -> json.addProperty("tier", tier));
        json.addProperty("onDuty", entry.onDuty());
        return json.toString();
    }

    private static @NotNull PresenceEntry fromJson(@NotNull String raw) {
        JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
        return new PresenceEntry(json.get("server").getAsString(), json.get("staff").getAsBoolean(),
                json.has("tier") ? Optional.of(json.get("tier").getAsString()) : Optional.empty(),
                json.get("onDuty").getAsBoolean());
    }
}
