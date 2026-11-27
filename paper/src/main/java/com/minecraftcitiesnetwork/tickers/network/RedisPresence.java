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
import redis.clients.jedis.AbstractPipeline;
import redis.clients.jedis.Response;
import redis.clients.jedis.exceptions.JedisConnectionException;
import redis.clients.jedis.exceptions.JedisException;
import redis.clients.jedis.params.ScanParams;
import redis.clients.jedis.params.SetParams;
import redis.clients.jedis.resps.ScanResult;

/**
 * Presence kept in Redis: one key per online player, refreshed by the server they are on and
 * left to expire if that server dies. A read that fails reads as "nobody is present". A write
 * passes over Redis being unreachable, which the subscription reports; anything else that goes
 * wrong with one is thrown for the writer to log.
 */
public final class RedisPresence implements Presence {

    public static final int DEFAULT_TTL_SECONDS = 60;
    /**
     * How long Redis must have been steady before absence is trusted: connected, or for a server
     * that has just started, running. It covers the slowest server's reconnect (retried at most
     * every 30 seconds) plus its next heartbeat, with room to spare.
     */
    public static final Duration DEFAULT_SETTLE = Duration.ofSeconds(60);

    private static final String PREFIX = "tickers:presence:";
    private static final int SCAN_COUNT = 200;
    /*
     * Both scripts check an entry's server and then write, in one step, so that another server's
     * write cannot slip in between. Redis has a compare-and-delete of its own (DELEX), but it
     * compares the whole value, and the rest of an entry changes while its server stays the same.
     *
     * An entry that cannot be read as JSON has no server: a removal leaves it to expire, and a
     * refresh replaces it. Each script takes many keys, which a Redis Cluster would refuse; the
     * plugin connects to a single Redis.
     */
    private static final String SERVER_OF = """
            local function serverOf(entry)
                local read, decoded = pcall(cjson.decode, entry)
                if read and type(decoded) == 'table' then
                    return decoded['server']
                end
                return nil
            end
            """;
    /** KEYS: presence keys. ARGV: the server. Deletes each key whose entry names that server. */
    private static final String REMOVE_FROM_SERVER = SERVER_OF + """
            for _, key in ipairs(KEYS) do
                local entry = redis.call('GET', key)
                if entry and serverOf(entry) == ARGV[1] then
                    redis.call('DEL', key)
                end
            end
            """;
    /**
     * KEYS: presence keys. ARGV: the server, the time-to-live in seconds, then one entry for each
     * key. Writes each entry whose key is absent, unreadable or already names that server.
     */
    private static final String REFRESH_ON_SERVER = SERVER_OF + """
            for index, key in ipairs(KEYS) do
                local entry = redis.call('GET', key)
                local server = entry and serverOf(entry)
                if not server or server == ARGV[1] then
                    redis.call('SET', key, ARGV[index + 2], 'EX', ARGV[2])
                end
            end
            """;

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
    public boolean touchAll(@NotNull Map<UUID, PresenceEntry> present) {
        if (present.isEmpty()) {
            return true;
        }
        // One round trip, so an unreachable Redis costs one timeout, not one for each player.
        try (AbstractPipeline pipeline = this.redis.client().pipelined()) {
            SetParams expiring = SetParams.setParams().ex(this.ttlSeconds);
            List<Response<String>> answers = new ArrayList<>();
            present.forEach((player, entry) -> answers.add(pipeline.set(PREFIX + player, toJson(entry), expiring)));
            pipeline.sync();
            // A pipeline does not throw what Redis refused: each refusal waits in its own answer.
            answers.forEach(Response::get);
            return true;
        } catch (JedisConnectionException ex) {
            // The subscription loop already reports the outage.
            return false;
        }
    }

    @Override
    public void refreshAll(@NotNull String server, @NotNull Map<UUID, PresenceEntry> present) {
        if (present.isEmpty()) {
            return;
        }
        List<String> keys = new ArrayList<>();
        List<String> arguments = new ArrayList<>(List.of(server, String.valueOf(this.ttlSeconds)));
        present.forEach((player, entry) -> {
            keys.add(PREFIX + player);
            arguments.add(toJson(entry));
        });
        // One round trip, so an unreachable Redis costs one timeout, not one for each player.
        try {
            this.redis.client().eval(REFRESH_ON_SERVER, keys, arguments);
        } catch (JedisConnectionException ex) {
            // The subscription loop already reports the outage; the next heartbeat writes them again.
        }
    }

    @Override
    public void removeFrom(@NotNull String server, @NotNull Collection<UUID> players) {
        if (players.isEmpty()) {
            return;
        }
        List<String> keys = players.stream().map(player -> PREFIX + player).toList();
        try {
            this.redis.client().eval(REMOVE_FROM_SERVER, keys, List.of(server));
        } catch (JedisConnectionException ex) {
            // The keys expire by themselves within their time-to-live.
        }
    }

    @Override
    public boolean healthy() {
        return this.redis.healthy();
    }

    @Override
    public boolean settled() {
        return this.redis.steadyFor().map(connected -> connected.compareTo(this.settle) >= 0).orElse(false);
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
