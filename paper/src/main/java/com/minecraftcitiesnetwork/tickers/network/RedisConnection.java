package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import java.io.Closeable;
import java.net.URI;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.JedisPubSub;
import redis.clients.jedis.RedisClient;
import redis.clients.jedis.SslOptions;
import redis.clients.jedis.UnifiedJedis;
import redis.clients.jedis.exceptions.JedisConnectionException;

/**
 * The Redis client, plus the one long-lived subscription. Redis is optional at runtime: when it
 * is unreachable the plugin keeps working, {@link #healthy()} turns false, and the subscription
 * retries with a growing delay.
 */
public final class RedisConnection implements Closeable {

    private static final int DEFAULT_PORT = 6379;
    private static final int TIMEOUT_MILLIS = 2_000;
    private static final long FIRST_RETRY_MILLIS = 1_000;
    private static final long MAX_RETRY_MILLIS = 30_000;
    private static final String UPTIME_FIELD = "uptime_in_seconds:";

    private final RedisClient client;
    private final ExecutorService redisExecutor;
    private final Logger logger;
    private final ConnectionHealth health = new ConnectionHealth(System::nanoTime);
    private final AtomicBoolean uptimeNotToldLogged = new AtomicBoolean();
    private volatile boolean closed;
    private volatile @Nullable JedisPubSub subscription;

    public RedisConnection(@NotNull NetworkSettings settings, @NotNull ExecutorService redisExecutor,
                           @NotNull Logger logger) {
        this.redisExecutor = redisExecutor;
        this.logger = logger;
        URI uri = URI.create(settings.redisUrl());
        DefaultJedisClientConfig.Builder config = DefaultJedisClientConfig.builder()
                .timeoutMillis(TIMEOUT_MILLIS);
        if ("rediss".equals(uri.getScheme())) {
            config.sslOptions(SslOptions.defaults());
        }
        if (!settings.redisUsername().isEmpty()) {
            config.user(settings.redisUsername());
        }
        if (!settings.redisPassword().isEmpty()) {
            config.password(settings.redisPassword());
        }
        this.client = RedisClient.builder()
                .hostAndPort(uri.getHost(), uri.getPort() == -1 ? DEFAULT_PORT : uri.getPort())
                .clientConfig(config.build())
                .build();
    }

    /** The client for ordinary commands. Calls throw when Redis is unreachable. */
    public @NotNull UnifiedJedis client() {
        return this.client;
    }

    /**
     * Subscribes to a channel on the Redis executor and keeps the subscription alive, retrying
     * after 1, 2, 4… seconds, up to 30, whenever it drops.
     */
    public void subscribe(@NotNull String channel, @NotNull Consumer<String> onMessage) {
        try {
            this.redisExecutor.execute(() -> subscribeLoop(channel, onMessage));
        } catch (RejectedExecutionException ex) {
            this.logger.log(Level.WARNING, "Could not start the Redis subscription.", ex);
        }
    }

    private void subscribeLoop(@NotNull String channel, @NotNull Consumer<String> onMessage) {
        long retryMillis = FIRST_RETRY_MILLIS;
        // One warning per outage: the retries below would otherwise fill the log.
        AtomicBoolean warned = new AtomicBoolean();
        while (!this.closed) {
            JedisPubSub pubSub = new JedisPubSub() {
                @Override
                public void onSubscribe(String subscribedChannel, int subscribedChannels) {
                    RedisConnection.this.health.connected(RedisConnection.this::redisUptime);
                    if (warned.getAndSet(false)) {
                        RedisConnection.this.logger.info("Reconnected to Redis. Alerts reach every server again.");
                    }
                }

                @Override
                public void onMessage(String messageChannel, String message) {
                    onMessage.accept(message);
                }
            };
            this.subscription = pubSub;
            try {
                // Blocks for as long as the subscription lives.
                this.client.subscribe(pubSub, channel);
            } catch (RuntimeException ex) {
                if (this.closed) {
                    return;
                }
                if (!warned.getAndSet(true)) {
                    // The message only: a connection error's stack trace says nothing an operator can act on.
                    this.logger.warning("Lost the connection to Redis (" + ex.getMessage() + "). Tickets keep"
                            + " working, but alerts reach only this server until it is back.");
                }
            }
            boolean wasConnected = this.health.healthy();
            this.health.disconnected();
            if (this.closed) {
                return;
            }
            if (wasConnected) {
                // It had connected and then dropped: start the delay again from the beginning.
                retryMillis = FIRST_RETRY_MILLIS;
            }
            try {
                Thread.sleep(retryMillis);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            }
            retryMillis = Math.min(retryMillis * 2, MAX_RETRY_MILLIS);
        }
    }

    /** How long Redis has been running; nothing when it will not say. */
    private @NotNull Duration redisUptime() {
        Optional<Duration> uptime;
        try {
            uptime = uptimeIn(this.client.info("server"));
        } catch (JedisConnectionException ex) {
            // An outage: the subscription reports it.
            return Duration.ZERO;
        } catch (RuntimeException ex) {
            // Redis answered and refused: an ACL without +info, a renamed command, a managed proxy.
            uptimeNotTold(ex.getMessage());
            return Duration.ZERO;
        }
        if (uptime.isEmpty()) {
            uptimeNotTold("its answer to INFO has no " + UPTIME_FIELD.replace(":", ""));
        }
        return uptime.orElse(Duration.ZERO);
    }

    /** Says once what it costs the operator, and what to change, when Redis keeps its uptime to itself. */
    private void uptimeNotTold(@Nullable String why) {
        if (this.uptimeNotToldLogged.compareAndSet(false, true)) {
            this.logger.info("Redis did not say how long it has been running (" + why + "). Each time this"
                    + " server starts, for its first minute staff who are not listed as online are not counted"
                    + " as away, so tickets are not put on hold and opening one is not refused for want of"
                    + " staff. To avoid that, let the Redis user run INFO (+info in its ACL).");
        }
    }

    /** Reads {@code uptime_in_seconds} out of what Redis answers to INFO; empty when it is not there. */
    static @NotNull Optional<Duration> uptimeIn(@NotNull String info) {
        for (String line : info.split("\\R")) {
            if (line.startsWith(UPTIME_FIELD)) {
                try {
                    return Optional.of(Duration.ofSeconds(
                            Long.parseLong(line.substring(UPTIME_FIELD.length()).trim())));
                } catch (NumberFormatException ex) {
                    return Optional.empty();
                }
            }
        }
        return Optional.empty();
    }

    /** Whether the subscription is connected, which is the plugin's measure of Redis being up. */
    public boolean healthy() {
        return this.health.healthy();
    }

    /**
     * How long what Redis holds has been building up without a break; empty while the subscription
     * is not connected. It counts from when the subscription last connected, except that a server
     * which has only just started counts from when Redis itself did: the rest of the network has
     * been writing to it all along.
     */
    public @NotNull Optional<Duration> steadyFor() {
        return this.health.steadyFor();
    }

    @Override
    public void close() {
        this.closed = true;
        this.health.close();
        JedisPubSub current = this.subscription;
        if (current != null && current.isSubscribed()) {
            try {
                current.unsubscribe();
            } catch (RuntimeException ex) {
                this.logger.log(Level.FINE, "Could not unsubscribe from Redis cleanly.", ex);
            }
        }
        this.client.close();
    }
}
