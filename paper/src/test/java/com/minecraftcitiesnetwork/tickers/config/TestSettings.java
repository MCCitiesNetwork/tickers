package com.minecraftcitiesnetwork.tickers.config;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/** The settings that ship in the jar, for tests. */
public final class TestSettings {

    private TestSettings() {
    }

    public static @NotNull TicketSettings defaults() {
        try {
            Path folder = Files.createTempDirectory("tickers-settings");
            return new ConfigFiles(folder, name -> TestSettings.class.getResourceAsStream("/" + name),
                    Logger.getLogger("test")).load("settings", TicketSettings.class);
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }
}
