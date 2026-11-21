package com.minecraftcitiesnetwork.tickers.network;

import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import redis.clients.jedis.exceptions.JedisException;

/**
 * The network-wide event bus. An event is handed to this server's listeners at once, then
 * published to Redis for the others; the copy Redis echoes back to the publisher is ignored.
 * So this server still sees its own events when Redis is down.
 */
public final class RedisEventBus implements EventBus {

    static final String CHANNEL = "tickers:events";

    private final RedisConnection redis;
    private final String serverId;
    private final Logger logger;
    private final LocalEventBus local;

    public RedisEventBus(@NotNull RedisConnection redis, @NotNull String serverId, @NotNull Logger logger) {
        this.redis = redis;
        this.serverId = serverId;
        this.logger = logger;
        this.local = new LocalEventBus(logger);
    }

    /** Starts listening for other servers' events. */
    public void start() {
        this.redis.subscribe(CHANNEL, this::received);
    }

    @Override
    public void publish(@NotNull TicketEventMessage message) {
        this.local.publish(message);
        try {
            this.redis.client().publish(CHANNEL, message.toJson());
        } catch (JedisException ex) {
            // The subscription loop reports the outage once; repeating it per event would flood the log.
            this.logger.log(Level.FINE, "Could not publish a ticket event to Redis.", ex);
        }
    }

    @Override
    public void subscribe(@NotNull Consumer<TicketEventMessage> listener) {
        this.local.subscribe(listener);
    }

    private void received(@NotNull String raw) {
        TicketEventMessage message;
        try {
            message = TicketEventMessage.fromJson(raw);
        } catch (RuntimeException ex) {
            this.logger.log(Level.WARNING, "Ignored a ticket event this version does not understand."
                    + " Are all servers on the same version of Tickers?", ex);
            return;
        }
        if (message.originServer().equals(this.serverId)) {
            return;
        }
        this.local.publish(message);
    }
}
