package com.minecraftcitiesnetwork.tickers.config;

import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** Where players' clients reach one server of the network. Used for transfer packets. */
@ConfigSerializable
public record ServerAddress(
        @Setting("host") @Required @NotNull String host,
        @Setting("port") int port
) {
}
