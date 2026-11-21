package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.tickers.config.NetworkSettings;
import com.minecraftcitiesnetwork.tickers.config.ServerAddress;
import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.testcontainers.containers.GenericContainer;

/** One Redis container for the whole run. Tests use their own key prefixes or channels. */
public abstract class AbstractRedisTest {

    private static final int REDIS_PORT = 6379;

    @SuppressWarnings("resource")
    protected static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7.4").withExposedPorts(REDIS_PORT);

    static {
        REDIS.start();
    }

    protected static @NotNull NetworkSettings settings(@NotNull String serverId) {
        String url = "redis://" + REDIS.getHost() + ":" + REDIS.getMappedPort(REDIS_PORT);
        return new NetworkSettings(serverId, url, "", "", Map.of(serverId, new ServerAddress("localhost", 25565)));
    }
}
