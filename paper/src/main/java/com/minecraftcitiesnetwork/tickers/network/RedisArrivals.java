package com.minecraftcitiesnetwork.tickers.network;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.minecraftcitiesnetwork.tickers.player.Place;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import redis.clients.jedis.exceptions.JedisConnectionException;
import redis.clients.jedis.params.SetParams;

/**
 * Arrivals kept in Redis, one short-lived key per moving player.
 *
 * <p>Only Redis being unreachable is passed over in silence, because the subscription reports
 * that. Anything else is thrown for the caller to log: a refused password or a command this Redis
 * does not know would otherwise leave every move ending at spawn with nothing to say why.
 */
public final class RedisArrivals implements Arrivals {

    public static final int DEFAULT_TTL_SECONDS = 60;

    private static final String PREFIX = "tickers:arrival:";

    private final RedisConnection redis;
    private final int ttlSeconds;

    public RedisArrivals(@NotNull RedisConnection redis, int ttlSeconds) {
        this.redis = redis;
        this.ttlSeconds = ttlSeconds;
    }

    @Override
    public boolean put(@NotNull UUID mover, @NotNull Arrival arrival) {
        try {
            this.redis.client().set(PREFIX + mover, toJson(arrival), SetParams.setParams().ex(this.ttlSeconds));
            return true;
        } catch (JedisConnectionException ex) {
            // The subscription loop already reports the outage.
            return false;
        }
    }

    @Override
    public @NotNull Optional<Arrival> take(@NotNull UUID mover) {
        try {
            return Optional.ofNullable(this.redis.client().getDel(PREFIX + mover)).map(RedisArrivals::fromJson);
        } catch (JedisConnectionException ex) {
            // The subscription loop already reports the outage. Someone sent here just before it stays
            // where they joined.
            return Optional.empty();
        }
    }

    @Override
    public void remove(@NotNull UUID mover) {
        try {
            this.redis.client().del(PREFIX + mover);
        } catch (JedisConnectionException ex) {
            // It is gone by itself within its time-to-live.
        }
    }

    private static @NotNull String toJson(@NotNull Arrival arrival) {
        JsonObject json = new JsonObject();
        switch (arrival) {
            case Arrival.ToPlayer toPlayer -> {
                json.addProperty("ticketId", toPlayer.ticketId());
                json.addProperty("target", toPlayer.target().toString());
            }
            case Arrival.ToPlace toPlace -> {
                Place place = toPlace.place();
                json.addProperty("server", place.server());
                json.addProperty("world", place.world());
                json.addProperty("x", place.x());
                json.addProperty("y", place.y());
                json.addProperty("z", place.z());
                json.addProperty("yaw", place.yaw());
                json.addProperty("pitch", place.pitch());
            }
        }
        return json.toString();
    }

    private static @NotNull Arrival fromJson(@NotNull String raw) {
        JsonObject json = JsonParser.parseString(raw).getAsJsonObject();
        if (json.has("target")) {
            return new Arrival.ToPlayer(json.get("ticketId").getAsLong(),
                    UUID.fromString(json.get("target").getAsString()));
        }
        return new Arrival.ToPlace(new Place(json.get("server").getAsString(), json.get("world").getAsString(),
                json.get("x").getAsDouble(), json.get("y").getAsDouble(), json.get("z").getAsDouble(),
                json.get("yaw").getAsFloat(), json.get("pitch").getAsFloat()));
    }
}
