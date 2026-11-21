package com.minecraftcitiesnetwork.tickers.config;

import java.util.Map;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** network.yml: this server's identity, Redis, and every server on the network. Not reloadable. */
@ConfigSerializable
public record NetworkSettings(
        @Setting("server-id") @Required @NotNull String serverId,
        @Setting("redis-url") @Required @NotNull String redisUrl,
        @Setting("redis-username") @Required @NotNull String redisUsername,
        @Setting("redis-password") @Required @NotNull String redisPassword,
        @Setting("servers") @Required @NotNull Map<String, ServerAddress> servers
) {
    public NetworkSettings {
        servers = Map.copyOf(servers);
        if (serverId.isBlank()) {
            throw new IllegalArgumentException("server-id must not be blank");
        }
        // Every server must be able to find itself: other servers transfer players to this entry.
        if (!servers.containsKey(serverId)) {
            throw new IllegalArgumentException("server-id '" + serverId + "' is not listed under servers");
        }
    }
}
