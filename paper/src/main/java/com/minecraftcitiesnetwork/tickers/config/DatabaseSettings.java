package com.minecraftcitiesnetwork.tickers.config;

import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.objectmapping.ConfigSerializable;
import org.spongepowered.configurate.objectmapping.meta.Required;
import org.spongepowered.configurate.objectmapping.meta.Setting;

/** database.yml. The url omits the jdbc: prefix, for example mariadb://localhost:3306/tickers. Not reloadable. */
@ConfigSerializable
public record DatabaseSettings(
        @Setting("url") @Required @NotNull String url,
        @Setting("username") @Required @NotNull String username,
        @Setting("password") @Required @NotNull String password
) {
}
