package com.minecraftcitiesnetwork.tickers.placeholders;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.tickers.TickersPlugin;
import com.minecraftcitiesnetwork.tickers.api.TicketsApi;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import java.io.IOException;
import java.nio.file.Path;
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

    private final PlaceholderCache cache = new PlaceholderCache();
    private @Nullable Runnable unregister;
    private @Nullable BukkitTask refreshTask;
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
        int refreshSeconds = readConfig(plugin, dataFolder);
        try {
            // Every PlaceholderAPI type lives in the expansion, so this class loads without it.
            this.unregister = TickersExpansion.register(this.cache, plugin.getPluginMeta().getVersion());
        } catch (LinkageError error) {
            plugin.getLogger().log(Level.SEVERE,
                    "PlaceholderAPI is enabled but its classes are not reachable from this module.", error);
            return;
        }
        schedule(plugin, refreshSeconds);
    }

    /** @throws IllegalStateException if the config cannot be read */
    private int readConfig(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        try {
            ConfigurationNode config = new ConfigFiles(dataFolder,
                    name -> PlaceholdersModule.class.getResourceAsStream("/" + name), plugin.getLogger()).load("config");
            this.topSize = Math.clamp(config.node("top-size").getInt(10), 1, 100);
            return Math.max(MIN_REFRESH_SECONDS, config.node("refresh-seconds").getInt(30));
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Could not read the placeholders module's config.yml", ex);
        }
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
        TicketsApi api = plugin.api();
        Set<UUID> staff = new HashSet<>();
        for (Player player : plugin.getServer().getOnlinePlayers()) {
            if (player.hasPermission(Permissions.STAFF)) {
                staff.add(player.getUniqueId());
            }
        }
        this.cache.keepOnly(staff);
        // A failure is already logged by the plugin; the placeholders keep their last numbers.
        api.queueCounts().thenAccept(this.cache::counts);
        api.leaderboard(this.topSize).thenAccept(this.cache::top);
        staff.forEach(player -> api.staffNumbers(player).thenAccept(numbers -> this.cache.staff(player, numbers)));
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull TickersPlugin plugin) {
        if (this.unregister == null) {
            return CompletableFuture.completedFuture(null);
        }
        try {
            schedule(plugin, readConfig(plugin, dataFolder()));
            return CompletableFuture.completedFuture(null);
        } catch (RuntimeException ex) {
            return CompletableFuture.failedFuture(ex);
        }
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
        }
        super.shutdown(plugin);
    }
}
