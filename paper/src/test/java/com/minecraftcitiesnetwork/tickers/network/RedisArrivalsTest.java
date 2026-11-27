package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import com.minecraftcitiesnetwork.tickers.config.ServerAddress;
import com.minecraftcitiesnetwork.tickers.player.Place;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.exceptions.JedisDataException;

class RedisArrivalsTest extends AbstractRedisTest {

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private RedisConnection connection;

    @BeforeEach
    void setUp() {
        this.connection = new RedisConnection(settings("lobby"), this.executor, Logger.getLogger("test"));
        this.connection.client().flushAll();
    }

    @AfterEach
    void tearDown() {
        this.connection.close();
        this.executor.shutdownNow();
    }

    @Test
    void anArrivalIsTakenOnceByAnyServer() {
        UUID mover = UUID.randomUUID();
        Arrival arrival = new Arrival.ToPlayer(7, UUID.randomUUID());
        new RedisArrivals(this.connection, 60).put(mover, arrival);

        // Read by the destination server, which has its own connection in real life.
        RedisArrivals destination = new RedisArrivals(this.connection, 60);
        Assertions.assertEquals(Optional.of(arrival), destination.take(mover));
        Assertions.assertEquals(Optional.empty(), destination.take(mover));
    }

    @Test
    void anArrivalAtASavedPlaceKeepsEveryCoordinate() {
        UUID mover = UUID.randomUUID();
        Arrival arrival = new Arrival.ToPlace(new Place("lobby", "world_nether", 1.5, 64.0, -3.25, 90.5f, -12.5f));
        RedisArrivals arrivals = new RedisArrivals(this.connection, 60);

        arrivals.put(mover, arrival);

        Assertions.assertEquals(Optional.of(arrival), arrivals.take(mover));
    }

    @Test
    void anArrivalExpires() throws InterruptedException {
        UUID mover = UUID.randomUUID();
        RedisArrivals arrivals = new RedisArrivals(this.connection, 1);
        arrivals.put(mover, new Arrival.ToPlayer(7, UUID.randomUUID()));

        Thread.sleep(1500);

        Assertions.assertEquals(Optional.empty(), arrivals.take(mover));
    }

    @Test
    void anErrorThatIsNotAnOutageIsThrownSoThatItGetsLogged() {
        // Redis answers, but refuses the command: as it would a wrong password, or a command it is too old for.
        UUID mover = UUID.randomUUID();
        this.connection.client().lpush("tickers:arrival:" + mover, "not an arrival");

        Assertions.assertThrows(JedisDataException.class, () -> new RedisArrivals(this.connection, 60).take(mover));
    }

    @Test
    void withRedisUnreachableNothingIsThrownAndNoDestinationIsTakenOrRecorded() {
        // Nothing listens on port 1, so every command fails at once.
        NetworkSettings nowhere = new NetworkSettings("lobby", "redis://localhost:1", "", "",
                Map.of("lobby", new ServerAddress("localhost", 25565)));
        try (RedisConnection unreachable = new RedisConnection(nowhere, this.executor, Logger.getLogger("test"))) {
            RedisArrivals arrivals = new RedisArrivals(unreachable, 60);
            Assertions.assertEquals(Optional.empty(), arrivals.take(UUID.randomUUID()));
            // And a destination that could not be recorded says so, so nobody is sent after it.
            Assertions.assertFalse(arrivals.put(UUID.randomUUID(), new Arrival.ToPlayer(7, UUID.randomUUID())));
        }
    }
}
