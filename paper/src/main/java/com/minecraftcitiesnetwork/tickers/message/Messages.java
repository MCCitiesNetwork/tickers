package com.minecraftcitiesnetwork.tickers.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.function.Function;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** Owns the one MessageContainer, reloaded in place so every class holding it sees new wording. */
public final class Messages {

    private static final String FILE = "messages";

    private final ConfigFiles files;
    private final MessageContainer container = new MessageContainer();

    public Messages(@NotNull ConfigFiles files) {
        this.files = files;
    }

    public @NotNull MessageContainer container() {
        return this.container;
    }

    /**
     * Loads the operator's messages.yml and fills its gaps from the bundled file, in memory only.
     * The operator's node is the receiver of the merge, so their wording wins.
     */
    public void reload(@NotNull Function<String, InputStream> bundledResource) throws IOException {
        ConfigurationNode operator = this.files.load(FILE);
        try (InputStream stream = bundledResource.apply(FILE + ".yml")) {
            if (stream == null) {
                throw new IOException("No bundled messages.yml in the jar");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            ConfigurationNode bundled = YamlConfigurationLoader.builder().source(() -> reader).build().load();
            operator.mergeFrom(bundled);
        }
        this.container.load(operator);
    }
}
