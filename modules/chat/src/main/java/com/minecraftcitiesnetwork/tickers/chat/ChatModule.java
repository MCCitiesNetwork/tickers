package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.tickers.TickersPlugin;
import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
import com.minecraftcitiesnetwork.tickers.api.TicketsApi;
import com.minecraftcitiesnetwork.tickers.config.ConfigFiles;
import io.papermc.paper.util.Tick;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Clock;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * A private chat for every ticket that is being handled, through CarbonChat, saved with the
 * ticket. Without CarbonChat this module does nothing.
 */
public final class ChatModule extends SimplePluginModule<TickersPlugin> {

    private @Nullable Runnable unregister;
    private @Nullable Runnable stopRetries;

    public ChatModule() {
    }

    @Override
    public void initialize(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("CarbonChat")) {
            plugin.getLogger().info("CarbonChat is not installed; tickets have no private chat.");
            return;
        }
        // Fallible work first: nothing is registered until the config has been read.
        ChatTexts texts = read(plugin, dataFolder);
        MembershipCache cache = new MembershipCache();
        Executor mainThread = task -> plugin.getServer().getScheduler().runTask(plugin, task);
        try {
            // Every CarbonChat type lives in the binding, so this class loads without CarbonChat.
            CarbonBinding binding = CarbonBinding.create(plugin.getServer());
            LocalSenders senders = new LocalSenders();
            // Anyone already on the server when the module starts.
            plugin.getServer().getOnlinePlayers().forEach(player -> senders.joined(player.getUniqueId()));
            binding.register(cache, texts, new TranscriptRecorder(cache, plugin.api().transcriptWriter(),
                    Clock.systemUTC()), senders);
            this.unregister = binding::unregister;
            registerListener(senders);
            TicketsApi api = plugin.api();
            MemberLookups lookups = new MemberLookups() {
                @Override
                public @NotNull CompletableFuture<Optional<TicketMembers>> ofTicket(long ticketId) {
                    return api.membersOfTicket(ticketId);
                }

                @Override
                public @NotNull CompletableFuture<Optional<TicketMembers>> ofPlayer(@NotNull UUID player) {
                    return api.membersOf(player);
                }

                @Override
                public @NotNull CompletableFuture<Map<UUID, Optional<String>>> namesOf(
                        @NotNull Collection<UUID> players) {
                    return api.names().namesOf(players);
                }
            };
            Later later = (wait, task) -> plugin.getServer().getScheduler()
                    .runTaskLater(plugin, task, Tick.tick().fromDuration(wait))::cancel;
            MembershipListener listener = new MembershipListener(lookups, cache, new ChatSwitcher(cache, binding,
                    plugin.api().chatReturn(), texts, mainThread, plugin.getLogger()), binding::isOnlineHere,
                    mainThread, later, plugin.getLogger());
            registerListener(listener);
            this.stopRetries = listener::close;
            // Tickets already being handled when this server started.
            plugin.getServer().getOnlinePlayers().forEach(player -> listener.seed(player.getUniqueId()));
        } catch (LinkageError | IllegalStateException error) {
            plugin.getLogger().log(Level.SEVERE,
                    "CarbonChat is enabled but could not be used by this module.", error);
        }
    }

    /** @throws IllegalStateException if the config cannot be read */
    private static @NotNull ChatTexts read(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        try {
            return ChatTexts.read(new ConfigFiles(dataFolder, name -> ChatModule.class.getResourceAsStream("/" + name),
                    plugin.getLogger()).load("config"));
        } catch (IOException | RuntimeException ex) {
            throw new IllegalStateException("Could not read the chat module's config.yml: " + ex.getMessage(), ex);
        }
    }

    @Override
    public void shutdown(@NotNull TickersPlugin plugin) {
        unregisterListeners();
        if (this.stopRetries != null) {
            // No event starts a lookup any more; those waiting to be tried again are dropped.
            this.stopRetries.run();
            this.stopRetries = null;
        }
        if (this.unregister != null) {
            this.unregister.run();
            this.unregister = null;
        }
        super.shutdown(plugin);
    }
}
