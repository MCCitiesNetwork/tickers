package com.minecraftcitiesnetwork.tickers.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;

/** The settings that ship in the jar, for tests. */
public final class TestSettings {

    private TestSettings() {
    }

    public static @NotNull TicketSettings defaults() {
        return with(Map.of());
    }

    /** The shipped settings with one key changed, such as {@code with("block-without-staff", true)}. */
    public static @NotNull TicketSettings with(@NotNull String key, @NotNull Object value) {
        return with(Map.of(key, value));
    }

    /** The shipped settings with some keys changed. A dotted key names a nested setting. */
    public static @NotNull TicketSettings with(@NotNull Map<String, Object> overrides) {
        try {
            Path folder = Files.createTempDirectory("tickers-settings");
            ConfigurationNode node = new ConfigFiles(folder, name -> TestSettings.class.getResourceAsStream("/" + name),
                    Logger.getLogger("test")).load("settings");
            for (Map.Entry<String, Object> override : overrides.entrySet()) {
                node.node((Object[]) override.getKey().split("\\.")).set(override.getValue());
            }
            TicketSettings settings = node.get(TicketSettings.class);
            if (settings == null) {
                throw new IllegalStateException("settings.yml is empty");
            }
            return settings;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
