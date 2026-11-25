package com.minecraftcitiesnetwork.tickers;

import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.config.TierSettings;
import com.minecraftcitiesnetwork.tickers.message.Messages;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Reloads the files that may change while the server runs. Everything is parsed first and
 * swapped only if all of it parsed, so a typo in one file leaves the previous settings in force.
 * network.yml and database.yml are never reloaded.
 *
 * <p>Reading files blocks: call {@link #reload()} off the main thread.
 */
public final class Reloader {

    private final ConfigFiles files;
    private final Messages messages;
    private final AtomicReference<TicketSettings> settings;
    private final AtomicReference<HelpMenuSettings> menu;
    private final AtomicReference<ShopSettings> shop;
    private final AtomicReference<TierSettings> tiers;
    private final Function<String, InputStream> bundled;
    private final Logger logger;

    public Reloader(@NotNull ConfigFiles files, @NotNull Messages messages,
                    @NotNull AtomicReference<TicketSettings> settings, @NotNull AtomicReference<HelpMenuSettings> menu,
                    @NotNull AtomicReference<ShopSettings> shop, @NotNull AtomicReference<TierSettings> tiers,
                    @NotNull Function<String, InputStream> bundled, @NotNull Logger logger) {
        this.files = files;
        this.messages = messages;
        this.settings = settings;
        this.menu = menu;
        this.shop = shop;
        this.tiers = tiers;
        this.bundled = bundled;
        this.logger = logger;
    }

    /**
     * One reload at a time: a second one waits for the first. Each rewrites the reference copies
     * under defaults/ and then reads them back, and swaps several things in; two at once could
     * read a half-written file, or leave settings from one paired with messages from the other.
     *
     * @return whether everything loaded, and so was swapped in
     */
    public synchronized boolean reload() {
        try {
            TicketSettings newSettings = this.files.load("settings", TicketSettings.class);
            HelpMenuSettings newMenu = HelpMenuSettings.read(this.files.load("help-menu"));
            ShopSettings newShop = ShopSettings.read(this.files.load("shop"));
            TierSettings newTiers = TierSettings.read(this.files.load("tiers"));
            // Messages reload in place, so they go last: by now nothing else can fail.
            this.messages.reload(this.bundled);
            this.settings.set(newSettings);
            this.menu.set(newMenu);
            this.shop.set(newShop);
            this.tiers.set(newTiers);
            return true;
        } catch (IOException | RuntimeException ex) {
            this.logger.log(Level.WARNING, "Reload failed; keeping the previous settings.", ex);
            return false;
        }
    }
}
