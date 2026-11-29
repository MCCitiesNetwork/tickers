package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.Await;
import com.minecraftcitiesnetwork.tickers.RecordingLog;
import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.Protocol;

class RedisConnectionTest extends AbstractRedisTest {

    private static final String NO_INFO_USER = "tickers-no-info";
    private static final String NO_INFO_PASSWORD = "secret";

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final RecordingLog log = new RecordingLog();
    private RedisConnection connection;

    @AfterEach
    void tearDown() {
        this.connection.close();
        this.executor.shutdownNow();
    }

    @Test
    void aRedisThatWillNotSayHowLongItHasBeenUpIsReportedOnceAndCountsAsJustStarted() {
        allowEverythingButInfo();
        NetworkSettings open = settings("lobby");
        this.connection = new RedisConnection(new NetworkSettings("lobby", open.redisUrl(), NO_INFO_USER,
                NO_INFO_PASSWORD, open.servers()), this.executor, this.log.logger());
        // Up for long enough that, had Redis answered, this server would count far more than this.
        Duration longerThanConnecting = Duration.ofSeconds(3);
        Assertions.assertTrue(Await.until(() -> uptimeAsSeenBy(open).compareTo(longerThanConnecting) >= 0));

        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(this.connection::healthy));

        Assertions.assertEquals(List.of(Level.INFO), this.log.levels());
        String said = this.log.records().getFirst().getMessage();
        Assertions.assertTrue(said.contains("+info"), said);
        Assertions.assertTrue(said.contains("NOPERM"), said);
        // No stack trace: there is nothing in one an operator can act on.
        Assertions.assertNull(this.log.records().getFirst().getThrown());
        Assertions.assertTrue(this.connection.steadyFor().orElseThrow().compareTo(longerThanConnecting) < 0);
    }

    @Test
    void aRedisThatSaysHowLongItHasBeenUpIsNotReported() {
        this.connection = new RedisConnection(settings("lobby"), this.executor, this.log.logger());

        this.connection.subscribe("tickers:test", message -> { });
        Assertions.assertTrue(Await.until(this.connection::healthy));

        Assertions.assertEquals(List.of(), this.log.levels());
    }

    /** A Redis user as a managed service or a careful operator would make one: no INFO. */
    private void allowEverythingButInfo() {
        try (RedisConnection admin = new RedisConnection(settings("lobby"), this.executor, Logger.getLogger("test"))) {
            admin.client().sendCommand(Protocol.Command.ACL, "SETUSER", NO_INFO_USER, "reset", "on",
                    ">" + NO_INFO_PASSWORD, "~*", "&*", "+@all", "-info");
        }
    }

    private @NotNull Duration uptimeAsSeenBy(@NotNull NetworkSettings settings) {
        try (RedisConnection asking = new RedisConnection(settings, this.executor, Logger.getLogger("test"))) {
            return RedisConnection.uptimeIn(asking.client().info("server")).orElseThrow();
        }
    }
}
