package com.minecraftcitiesnetwork.tickers.webhooks;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.tickers.TickersPlugin;
import com.minecraftcitiesnetwork.tickers.config.BackgroundReload;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Posts ticket events to Discord webhooks. It needs no other plugin. */
public final class WebhooksModule extends SimplePluginModule<TickersPlugin> {

    private static final long FIRST_RETRY_MILLIS = 1_000;

    private final AtomicReference<WebhookSettings> settings = new AtomicReference<>(
            new WebhookSettings(List.of(), Map.of()));
    private @Nullable ScheduledExecutorService executor;
    private @Nullable WebhookSender sender;
    private @Nullable BackgroundReload reloads;

    public WebhooksModule() {
    }

    @Override
    public void initialize(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        // Fallible work first: nothing is registered until the config has been read.
        this.settings.set(read(plugin, dataFolder));
        ScheduledExecutorService pool = Executors.newSingleThreadScheduledExecutor(task -> {
            Thread thread = new Thread(task, "Tickers-Webhooks");
            thread.setDaemon(true);
            return thread;
        });
        this.executor = pool;
        WebhookSender posts = new WebhookSender(pool, FIRST_RETRY_MILLIS, plugin.getLogger());
        this.sender = posts;
        registerListener(new TicketEventListener(new WebhookDispatcher(this.settings, posts), plugin.api().names(),
                plugin.getLogger()));
    }

    /** @throws IllegalStateException if the config cannot be read */
    private static @NotNull WebhookSettings read(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        try {
            return WebhookSettings.read(new ConfigFiles(dataFolder,
                    name -> WebhooksModule.class.getResourceAsStream("/" + name), plugin.getLogger()).load("config"));
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Could not read the webhooks module's config.yml: " + ex.getMessage(), ex);
        }
    }

    @Override
    public @NotNull CompletableFuture<Void> reload(@NotNull TickersPlugin plugin) {
        if (this.reloads == null) {
            this.reloads = BackgroundReload.onServer(plugin);
        }
        // Read here, on the main thread: the module may have been shut down by the time the file is read.
        Path folder = dataFolder();
        // A read that fails leaves the previous webhooks in force.
        return this.reloads.reload(() -> read(plugin, folder), this.settings::set);
    }

    @Override
    public void shutdown(@NotNull TickersPlugin plugin) {
        unregisterListeners();
        if (this.executor != null) {
            // Posts still waiting to retry are dropped: the server is stopping.
            this.executor.shutdownNow();
            this.executor = null;
        }
        if (this.sender != null) {
            this.sender.close();
            this.sender = null;
        }
        super.shutdown(plugin);
    }
}
