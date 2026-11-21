package com.minecraftcitiesnetwork.tickers.config;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZoneId;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BundledConfigTest {

    @Test
    void everyBundledSettingsFileParsesIntoItsRecord(@TempDir Path dataFolder) throws IOException {
        ConfigFiles files = new ConfigFiles(dataFolder, name -> getClass().getResourceAsStream("/" + name),
                Logger.getLogger("test"));

        Assertions.assertEquals("lobby", files.load("network", NetworkSettings.class).serverId());
        Assertions.assertEquals("tickers", files.load("database", DatabaseSettings.class).username());
        TicketSettings settings = files.load("settings", TicketSettings.class);
        Assertions.assertEquals(60, settings.type("help").cooldownSeconds());
        Assertions.assertEquals(300, settings.type("report").cooldownSeconds());
        Assertions.assertEquals(0, settings.type("unknown").cooldownSeconds());
        Assertions.assertEquals(1000, settings.description().maxLength());
        Assertions.assertEquals(8, settings.description().maxLines());
        Assertions.assertEquals(8, settings.queuePageSize());
        Assertions.assertEquals(4, settings.rejectReasons().size());
        Assertions.assertEquals(ZoneId.of("UTC"), settings.zone());
        Assertions.assertEquals(CreditMode.ALL_HANDLERS, settings.creditMode());
        Assertions.assertEquals(600, settings.hold().graceSeconds());
        Assertions.assertEquals(60, settings.hold().noticeSeconds());
        Assertions.assertEquals(15, settings.awayDebounceSeconds());
    }

    @Test
    void aSettingsFileFromBeforeHoldsExistedStillLoadsWithTheDefaults(@TempDir Path dataFolder) throws IOException {
        Files.writeString(dataFolder.resolve("settings.yml"), """
                types: {}
                description:
                  max-length: 1000
                  max-lines: 8
                new-ticket-sound: ""
                time-zone: "UTC"
                reject-reasons: []
                """);
        ConfigFiles files = new ConfigFiles(dataFolder, name -> getClass().getResourceAsStream("/" + name),
                Logger.getLogger("test"));

        TicketSettings settings = files.load("settings", TicketSettings.class);

        Assertions.assertEquals(600, settings.hold().graceSeconds());
        Assertions.assertEquals(60, settings.hold().noticeSeconds());
        Assertions.assertEquals(15, settings.awayDebounceSeconds());
    }

    @Test
    void aSettingsFileFromBeforeCreditModeExistedStillLoadsWithTheDefault(@TempDir Path dataFolder) throws IOException {
        ConfigFiles files = new ConfigFiles(dataFolder, name -> getClass().getResourceAsStream("/" + name),
                Logger.getLogger("test"));
        files.load("settings");
        Path live = dataFolder.resolve("settings.yml");
        String withoutCreditMode = Files.readString(live).replace("credit-mode: ALL_HANDLERS", "");
        Assertions.assertFalse(withoutCreditMode.contains("credit-mode:"));
        Files.writeString(live, withoutCreditMode);

        Assertions.assertEquals(CreditMode.ALL_HANDLERS, files.load("settings", TicketSettings.class).creditMode());
    }

    @Test
    void anOperatorFileIsNeverOverwrittenAndTheReferenceCopyAlwaysIs(@TempDir Path dataFolder) throws IOException {
        Files.writeString(dataFolder.resolve("settings.yml"), "queue-page-size: 3\n");
        Files.createDirectories(dataFolder.resolve("defaults"));
        Files.writeString(dataFolder.resolve("defaults/settings.yml"), "stale");
        ConfigFiles files = new ConfigFiles(dataFolder, name -> getClass().getResourceAsStream("/" + name),
                Logger.getLogger("test"));

        files.load("settings");

        Assertions.assertEquals("queue-page-size: 3\n", Files.readString(dataFolder.resolve("settings.yml")));
        Assertions.assertNotEquals("stale", Files.readString(dataFolder.resolve("defaults/settings.yml")));
    }
}
