package com.minecraftcitiesnetwork.tickers.placeholders;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.tickers.TickersPlugin;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.config.BackgroundReload;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Level;
import org.bukkit.entity.Player;
import org.bukkit.scheduler.BukkitTask;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * PlaceholderAPI placeholders for the queue counts, the viewing staff member's own numbers and
 * the leaderboard. Without PlaceholderAPI this module does nothing.
 */
public final class PlaceholdersModule extends SimplePluginModule<TickersPlugin> {

    private static final long TICKS_PER_SECOND = 20;
    private static final int MIN_REFRESH_SECONDS = 5;
    /** How long one refresh's numbers are waited for before the next refresh is let out without them. */
    private static final Duration GIVE_UP_AFTER = Duration.ofMinutes(2);

    private final PlaceholderCache cache = new PlaceholderCache();
    private @Nullable Runnable unregister;
    private @Nullable BukkitTask refreshTask;
    /** One for as long as the module runs, so a reload cannot let a second refresh out beside one still out. */
    private @Nullable PlaceholderRefresher refresher;
    private @Nullable BackgroundReload reloads;
    private volatile int topSize = 10;

    public PlaceholdersModule() {
    }

    @Override
    public void initialize(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlaceholderAPI")) {
            plugin.getLogger().info("PlaceholderAPI is not installed; no ticket placeholders are registered.");
            return;
        }
        // Fallible work first: nothing is registered until the config has been read.
        Config config = readConfig(plugin, dataFolder);
        try {
            // Every PlaceholderAPI type lives in the expansion, so this class loads without it.
            this.unregister = TickersExpansion.register(this.cache, plugin.getPluginMeta().getVersion());
        } catch (LinkageError error) {
            plugin.getLogger().log(Level.SEVERE,
                    "PlaceholderAPI is enabled but its classes are not reachable from this module.", error);
            return;
        }
        this.refresher = new PlaceholderRefresher(PlaceholderNumbers.of(plugin.api()), this.cache, GIVE_UP_AFTER);
        apply(plugin, config);
    }

    /** What config.yml holds. */
    private record Config(int refreshSeconds, int topSize) {
    }

    /** @throws IllegalStateException if the config cannot be read */
    private static @NotNull Config readConfig(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        try {
            ConfigurationNode config = new ConfigFiles(dataFolder,
                    name -> PlaceholdersModule.class.getResourceAsStream("/" + name), plugin.getLogger()).load("config");
            return new Config(Math.max(MIN_REFRESH_SECONDS, config.node("refresh-seconds").getInt(30)),
                    Math.clamp(config.node("top-size").getInt(10), 1, 100));
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Could not read the placeholders module's config.yml: "
                    + ex.getMessage(), ex);
        }
    }

    /** Main thread: puts a config in force. */
    private void apply(@NotNull TickersPlugin plugin, @NotNull Config config) {
        if (this.unregister == null) {
            // Shut down while the file was being read: no timer must be started.
            return;
        }
        this.topSize = config.topSize();
        schedule(plugin, config.refreshSeconds());
    }

    private void schedule(@NotNull TickersPlugin plugin, int refreshSeconds) {
        if (this.refreshTask != null) {
            this.refreshTask.cancel();
        }
        this.refreshTask = plugin.getServer().getScheduler().runTaskTimer(plugin, () -> refresh(plugin), 1L,
                refreshSeconds * TICKS_PER_SECOND);
    }

    /** Main thread: reads who is online here, then asks for fresh numbers in the background. */
    private void refresh(@NotNull TickersPlugin plugin) {
        PlaceholderRefresher current = this.refresher;
        if (current == null) {
            return;
        }
        Set<UUID> staff = new HashSet<>();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.hasPermission(Permissions.STAFF)) {
                staff.add(player.getUniqueId());
            }
        }
        current.refresh(staff, this.topSize);
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull TickersPlugin plugin) {
        if (this.unregister == null) {
            return CompletableFuture.completedFuture(null);
        }
        if (this.reloads == null) {
            this.reloads = BackgroundReload.onServer(plugin);
        }
        // Read here, on the main thread: the module may have been shut down by the time the file is read.
        Path folder = dataFolder();
        // A read that fails leaves the previous timing in force.
        return this.reloads.reload(() -> readConfig(plugin, folder), config -> apply(plugin, config));
    }

    @Override
    public void shutdown(@NotNull TickersPlugin plugin) {
        if (this.refreshTask != null) {
            this.refreshTask.cancel();
            this.refreshTask = null;
        }
        if (this.unregister != null) {
            this.unregister.run();
            this.unregister = null;
            this.refresher = null;
        }
        super.shutdown(plugin);
    }
}
