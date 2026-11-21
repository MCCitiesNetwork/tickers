package com.minecraftcitiesnetwork.tickers.config;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** Help menus for tests: the one that ships, or one written inline. */
public final class TestMenus {

    private TestMenus() {
    }

    public static @NotNull HelpMenuSettings shipped() {
        try (InputStream stream = TestMenus.class.getResourceAsStream("/help-menu.yml")) {
            if (stream == null) {
                throw new IllegalStateException("help-menu.yml is not on the classpath");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return HelpMenuSettings.read(YamlConfigurationLoader.builder().source(() -> reader).build().load());
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    /** Reads an inline menu, failing the test if it does not parse. */
    public static @NotNull HelpMenuSettings read(@NotNull String yaml) {
        try {
            return HelpMenuSettings.read(node(yaml));
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    public static @NotNull ConfigurationNode node(@NotNull String yaml) {
        try {
            return YamlConfigurationLoader.builder().source(() -> new BufferedReader(new StringReader(yaml))).build().load();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
