package com.minecraftcitiesnetwork.tickers.notifications;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.tickers.TickersPlugin;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Sends ticket notifications through player-notifications, so each person chooses how every
 * kind reaches them. Without that plugin this module does nothing; live in-game alerts come
 * from Tickers itself either way.
 */
public final class NotificationsModule extends SimplePluginModule<TickersPlugin> {

    private final AtomicReference<NoticeTexts> texts = new AtomicReference<>(new NoticeTexts(3600, Map.of()));
    private @Nullable Runnable unregister;

    public NotificationsModule() {
    }

    @Override
    public void initialize(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("PlayerNotifications")) {
            plugin.getLogger().info("PlayerNotifications is not installed; no ticket notifications are sent.");
            return;
        }
        // Fallible work first: nothing is registered until the config has been read.
        this.texts.set(read(plugin, dataFolder));
        try {
            Path snippet = DefaultsSnippetWriter.write(dataFolder);
            plugin.getLogger().info("Suggested default channels for ticket notifications are in " + snippet + ".");
        } catch (IOException ex) {
            // Only a convenience: the notifications work without it.
            plugin.getLogger().log(Level.WARNING, "Could not write the suggested notification defaults.", ex);
        }
        try {
            // Every player-notifications type lives in the binding, so this class loads without it.
            Optional<PnBinding> binding = PnBinding.find(plugin.getServer().getServicesManager(), Clock.systemUTC(),
                    plugin.getLogger());
            if (binding.isEmpty()) {
                plugin.getLogger().warning("PlayerNotifications is enabled but offers no service; not using it.");
                return;
            }
            binding.get().register(notice -> this.texts.get().render(notice));
            this.unregister = binding.get()::unregister;
            registerListener(new TicketNotifier(Directory.of(plugin.api()), binding.get(), this.texts,
                    Clock.systemUTC(), plugin.getLogger()));
        } catch (LinkageError error) {
            plugin.getLogger().log(Level.SEVERE,
                    "PlayerNotifications is enabled but its classes are not reachable from this module.", error);
        }
    }

    /** @throws IllegalStateException if the config cannot be read */
    private static @NotNull NoticeTexts read(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        try {
            return NoticeTexts.read(new ConfigFiles(dataFolder,
                    name -> NotificationsModule.class.getResourceAsStream("/" + name), plugin.getLogger())
                    .load("config"));
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Could not read the notifications module's config.yml: "
                    + ex.getMessage(), ex);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull TickersPlugin plugin) {
        try {
            this.texts.set(read(plugin, dataFolder()));
            return CompletableFuture.completedFuture(null);
        } catch (RuntimeException ex) {
            // The previous wording stays in force.
            return CompletableFuture.failedFuture(ex);
        }
    }

    @Override
    public void shutdown(@NotNull TickersPlugin plugin) {
        unregisterListeners();
        if (this.unregister != null) {
            this.unregister.run();
            this.unregister = null;
        }
        super.shutdown(plugin);
    }
}
