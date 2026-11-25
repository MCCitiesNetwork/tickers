package com.minecraftcitiesnetwork.tickers.fireworks;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.tickers.TickersPlugin;
import com.minecraftcitiesnetwork.tickers.config.BackgroundReload;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A harmless firework for each staff member credited when a ticket is resolved, sent as packets
 * through packetevents. Without packetevents this module does nothing.
 */
public final class FireworksModule extends SimplePluginModule<TickersPlugin> {

    private final AtomicReference<FireworkSettings> settings = new AtomicReference<>();
    private boolean active;
    private @Nullable BackgroundReload reloads;

    public FireworksModule() {
    }

    @Override
    public void initialize(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("packetevents")) {
            plugin.getLogger().info("packetevents is not installed; no fireworks are shown when a ticket is resolved.");
            return;
        }
        // Fallible work first: nothing is registered until the config has been read.
        this.settings.set(read(plugin, dataFolder));
        try {
            // Every packetevents type lives in PacketFireworks, so this class loads without it.
            registerListener(new FireworkListener(plugin, new PacketFireworks(), this.settings));
            this.active = true;
        } catch (LinkageError error) {
            plugin.getLogger().log(Level.SEVERE,
                    "packetevents is enabled but its classes are not reachable from this module.", error);
        }
    }

    /** @throws IllegalStateException if the config cannot be read */
    private static @NotNull FireworkSettings read(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        try {
            return FireworkSettings.read(new ConfigFiles(dataFolder,
                    name -> FireworksModule.class.getResourceAsStream("/" + name), plugin.getLogger()).load("config"));
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Could not read the fireworks module's config.yml: " + ex.getMessage(),
                    ex);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull TickersPlugin plugin) {
        if (!this.active) {
            return CompletableFuture.completedFuture(null);
        }
        if (this.reloads == null) {
            this.reloads = BackgroundReload.onServer(plugin);
        }
        // Read here, on the main thread: the module may have been shut down by the time the file is read.
        Path folder = dataFolder();
        // A read that fails leaves the previous firework in force.
        return this.reloads.reload(() -> read(plugin, folder), this.settings::set);
    }

    @Override
    public void shutdown(@NotNull TickersPlugin plugin) {
        unregisterListeners();
        this.active = false;
        super.shutdown(plugin);
    }
}
