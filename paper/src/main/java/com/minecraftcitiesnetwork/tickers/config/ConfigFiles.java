package com.minecraftcitiesnetwork.tickers.config;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Function;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.NodeStyle;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/**
 * Loads operator-editable files. The bundled default is copied only when the operator's file is
 * absent, and the operator's file is never written again: re-saving would strip their comments.
 */
public final class ConfigFiles {

    private final Path dataFolder;
    private final Function<String, InputStream> bundledResource;
    private final Logger logger;

    public ConfigFiles(@NotNull Path dataFolder, @NotNull Function<String, InputStream> bundledResource,
                       @NotNull Logger logger) {
        this.dataFolder = dataFolder;
        this.bundledResource = bundledResource;
        this.logger = logger;
    }

    /**
     * Copies the default if absent, rewrites the reference copy under defaults/, warns about keys
     * the default has and the operator's file lacks, and returns the operator's node.
     */
    public @NotNull ConfigurationNode load(@NotNull String name) throws IOException {
        Path live = this.dataFolder.resolve(name + ".yml");
        Path reference = this.dataFolder.resolve("defaults").resolve(name + ".yml");
        Files.createDirectories(reference.getParent());
        byte[] bytes;
        try (InputStream bundled = this.bundledResource.apply(name + ".yml")) {
            if (bundled == null) {
                throw new IOException("No bundled " + name + ".yml in the jar");
            }
            bytes = bundled.readAllBytes();
        }
        // The reference copy is rewritten on every start; the live file only when absent.
        Files.write(reference, bytes);
        if (Files.notExists(live)) {
            Files.write(live, bytes);
        }
        ConfigurationNode operator = yamlLoader().path(live).build().load();
        // From memory, not read back from the reference copy: nothing can then see that file half-written.
        ConfigurationNode defaults = yamlLoader().source(() -> new BufferedReader(new InputStreamReader(
                new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))).build().load();
        List<String> missing = ConfigKeyGaps.missingKeys(defaults, operator);
        if (!missing.isEmpty()) {
            this.logger.warning(name + ".yml is missing keys added in this version: " + missing
                    + ". See defaults/" + name + ".yml.");
        }
        return operator;
    }

    /** Loads a file into its settings record. */
    public <T> @NotNull T load(@NotNull String name, @NotNull Class<T> type) throws IOException {
        T loaded = load(name).get(type);
        if (loaded == null) {
            throw new IOException(name + ".yml is empty");
        }
        return loaded;
    }

    private static @NotNull YamlConfigurationLoader.Builder yamlLoader() {
        return YamlConfigurationLoader.builder().nodeStyle(NodeStyle.BLOCK);
    }
}
