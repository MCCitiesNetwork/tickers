package com.minecraftcitiesnetwork.tickers.network;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RedisEventBusTest extends AbstractRedisTest {

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final List<RedisConnection> connections = new CopyOnWriteArrayList<>();

    @AfterEach
    void tearDown() {
        this.connections.forEach(RedisConnection::close);
        this.executor.shutdownNow();
    }

    @Test
    void aMessageFromOneServerReachesTheOtherAndThePublisherSeesItExactlyOnce() throws InterruptedException {
        RedisEventBus lobby = bus("lobby");
        RedisEventBus survival = bus("survival");
        List<TicketEventMessage> onLobby = new CopyOnWriteArrayList<>();
        List<TicketEventMessage> onSurvival = new CopyOnWriteArrayList<>();
        lobby.subscribe(onLobby::add);
        survival.subscribe(onSurvival::add);
        TicketEventMessage message = TestEvents.opened("lobby", UUID.randomUUID());

        lobby.publish(message);

        waitUntil(() -> !onSurvival.isEmpty());
        Assertions.assertEquals(List.of(message), onSurvival);
        // Give the publisher's own echo time to arrive, then check it was ignored.
        Thread.sleep(300);
        Assertions.assertEquals(List.of(message), onLobby);
    }

    @Test
    void aListenerThatThrowsDoesNotStopTheNextListener() {
        RedisEventBus lobby = bus("lobby");
        List<TicketEventMessage> received = new CopyOnWriteArrayList<>();
        lobby.subscribe(message -> {
            throw new IllegalStateException("boom");
        });
        lobby.subscribe(received::add);

        lobby.publish(TestEvents.opened("lobby", UUID.randomUUID()));

        Assertions.assertEquals(1, received.size());
    }

    private @NotNull RedisEventBus bus(@NotNull String serverId) {
        RedisConnection connection = new RedisConnection(settings(serverId), this.executor, Logger.getLogger("test"));
        this.connections.add(connection);
        RedisEventBus bus = new RedisEventBus(connection, serverId, Logger.getLogger("test"));
        bus.start();
        waitUntil(connection::healthy);
        return bus;
    }

    private static void waitUntil(@NotNull java.util.function.BooleanSupplier condition) {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                Assertions.fail("condition not met within 5 seconds");
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                Assertions.fail("interrupted");
            }
        }
    }
}
