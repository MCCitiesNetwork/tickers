package com.minecraftcitiesnetwork.tickers;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PluginDescriptorTest {

    @Test
    void theDescriptorNamesTheMainClassAndHasItsVersionExpanded() throws IOException {
        String descriptor = descriptor();

        Assertions.assertTrue(descriptor.contains("main: " + TickersPlugin.class.getName()));
        Assertions.assertFalse(descriptor.contains("${"), "the version placeholder was not expanded");
    }

    @Test
    void theDescriptorDeclaresNoCommandsBlock() throws IOException {
        Assertions.assertFalse(descriptor().contains("\ncommands:"), "commands are registered through Brigadier");
    }

    private static @NotNull String descriptor() throws IOException {
        try (InputStream stream = TickersPlugin.class.getResourceAsStream("/paper-plugin.yml")) {
            Assertions.assertNotNull(stream, "paper-plugin.yml is not on the classpath");
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
