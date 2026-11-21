package com.minecraftcitiesnetwork.tickers.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** Tiers for tests: the ones that ship, or ones written inline. */
public final class TestTiers {

    private TestTiers() {
    }

    public static @NotNull TierSettings shipped() {
        try (InputStream stream = TestTiers.class.getResourceAsStream("/tiers.yml")) {
            if (stream == null) {
                throw new IllegalStateException("tiers.yml is not on the classpath");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return TierSettings.read(YamlConfigurationLoader.builder().source(() -> reader).build().load());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Reads inline tiers; a file that should not parse throws the reason. */
    public static @NotNull TierSettings read(@NotNull String yaml) throws ConfigurateException {
        return TierSettings.read(YamlConfigurationLoader.builder()
                .source(() -> new BufferedReader(new StringReader(yaml))).build().load());
    }
}
