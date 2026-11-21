package com.minecraftcitiesnetwork.tickers.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** Shops for tests: the one that ships, or one written inline. */
public final class TestShops {

    private TestShops() {
    }

    public static @NotNull ShopSettings shipped() {
        try (InputStream stream = TestShops.class.getResourceAsStream("/shop.yml")) {
            if (stream == null) {
                throw new IllegalStateException("shop.yml is not on the classpath");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return ShopSettings.read(YamlConfigurationLoader.builder().source(() -> reader).build().load());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Reads an inline shop, failing the test if it does not parse. */
    public static @NotNull ShopSettings read(@NotNull String yaml) {
        try {
            return ShopSettings.read(YamlConfigurationLoader.builder()
                    .source(() -> new BufferedReader(new StringReader(yaml))).build().load());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
