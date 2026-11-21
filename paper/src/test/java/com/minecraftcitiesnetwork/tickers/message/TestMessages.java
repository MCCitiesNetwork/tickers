package com.minecraftcitiesnetwork.tickers.message;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.BufferedReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/** The messages.yml that ships in the jar, for tests that assert wording or keys. */
public final class TestMessages {

    private TestMessages() {
    }

    public static @NotNull MessageContainer shipped() {
        MessageContainer container = new MessageContainer();
        container.load(shippedNode());
        return container;
    }

    /** Every dotted key in the shipped file, without the prefix. */
    public static @NotNull List<String> shippedKeys() {
        List<String> keys = new ArrayList<>();
        collect(shippedNode(), keys);
        keys.remove("prefix");
        return keys;
    }

    private static void collect(@NotNull ConfigurationNode node, @NotNull List<String> keys) {
        if (!node.isMap()) {
            keys.add(Arrays.stream(node.path().array()).map(String::valueOf).collect(Collectors.joining(".")));
            return;
        }
        for (ConfigurationNode child : node.childrenMap().values()) {
            collect(child, keys);
        }
    }

    private static @NotNull ConfigurationNode shippedNode() {
        try (InputStream stream = TestMessages.class.getResourceAsStream("/messages.yml")) {
            if (stream == null) {
                throw new IllegalStateException("messages.yml is not on the classpath");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return YamlConfigurationLoader.builder().source(() -> reader).build().load();
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
