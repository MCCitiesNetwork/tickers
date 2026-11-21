package com.minecraftcitiesnetwork.tickers;

import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TestMenus;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TestTiers;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.config.TierSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.Messages;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ReloaderTest {

    @TempDir
    Path dataFolder;

    private final Function<String, InputStream> bundled = name -> getClass().getResourceAsStream("/" + name);
    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final AtomicReference<HelpMenuSettings> menu = new AtomicReference<>(TestMenus.shipped());
    private final AtomicReference<ShopSettings> shop = new AtomicReference<>(TestShops.shipped());
    private final AtomicReference<TierSettings> tiers = new AtomicReference<>(TestTiers.shipped());
    private Messages messages;
    private Reloader reloader;

    @BeforeEach
    void setUp() throws IOException {
        ConfigFiles files = new ConfigFiles(this.dataFolder, this.bundled, Logger.getLogger("test"));
        this.messages = new Messages(files);
        this.messages.reload(this.bundled);
        this.reloader = new Reloader(files, this.messages, this.settings, this.menu, this.shop, this.tiers,
                this.bundled,
                Logger.getLogger("test"));
        // The first reload copies the defaults into the data folder.
        Assertions.assertTrue(this.reloader.reload());
    }

    @Test
    void aValidReloadSwapsSettingsMenuAndMessages() throws IOException {
        replaceIn("settings.yml", "queue-page-size: 8", "queue-page-size: 3");
        replaceIn("help-menu.yml", "columns: 2", "columns: 4");
        Files.writeString(this.dataFolder.resolve("messages.yml"), "cancel:\n  done: 'mine'\n");

        Assertions.assertTrue(this.reloader.reload());

        Assertions.assertEquals(3, this.settings.get().queuePageSize());
        Assertions.assertEquals(4, this.menu.get().columns());
        Assertions.assertEquals("mine", this.messages.container().miniMessageFormattedFor(MessageKeys.CANCEL_DONE));
    }

    @Test
    void aBrokenHelpMenuKeepsEveryPreviousSettingInForce() throws IOException {
        replaceIn("settings.yml", "queue-page-size: 8", "queue-page-size: 3");
        replaceIn("help-menu.yml", "- player-command: 'claimhelp'", "- teleport: 'spawn'");
        Files.writeString(this.dataFolder.resolve("messages.yml"), "cancel:\n  done: 'mine'\n");

        Assertions.assertFalse(this.reloader.reload());

        Assertions.assertEquals(8, this.settings.get().queuePageSize());
        Assertions.assertEquals(9, this.menu.get().buttons().size());
        Assertions.assertNotEquals("mine", this.messages.container().miniMessageFormattedFor(MessageKeys.CANCEL_DONE));
    }

    @Test
    void theTiersAreReloadedWithEverythingElse() throws IOException {
        replaceIn("tiers.yml", "id: admin", "id: owner");

        Assertions.assertTrue(this.reloader.reload());

        Assertions.assertTrue(this.tiers.get().tier("owner").isPresent());
    }

    @Test
    void theShopIsReloadedWithEverythingElse() throws IOException {
        replaceIn("shop.yml", "enabled: true", "enabled: false");

        Assertions.assertTrue(this.reloader.reload());

        Assertions.assertFalse(this.shop.get().enabled());
    }

    @Test
    void aBrokenSettingsFileKeepsThePreviousSettings() throws IOException {
        replaceIn("settings.yml", "time-zone: \"UTC\"", "time-zone: \"Mars/Olympus\"");

        Assertions.assertFalse(this.reloader.reload());

        Assertions.assertEquals("UTC", this.settings.get().timeZone());
    }

    private void replaceIn(String file, String from, String to) throws IOException {
        Path path = this.dataFolder.resolve(file);
        String text = Files.readString(path);
        Assertions.assertTrue(text.contains(from), file + " does not contain: " + from);
        Files.writeString(path, text.replace(from, to));
    }
}
