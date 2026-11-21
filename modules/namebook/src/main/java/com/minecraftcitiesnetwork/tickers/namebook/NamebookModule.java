package com.minecraftcitiesnetwork.tickers.namebook;

import com.minecraftcitiesnetwork.pluginInfrastructure.modules.SimplePluginModule;
import com.minecraftcitiesnetwork.tickers.TickersPlugin;
import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import java.nio.file.Path;
import java.util.Optional;
import java.util.logging.Level;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Looks names up through Namebook when it is installed, so players who joined before Tickers
 * was installed, and Bedrock players, can be found too. Without Namebook this module does
 * nothing and Tickers uses the players it has seen join.
 */
public final class NamebookModule extends SimplePluginModule<TickersPlugin> {

    /** What Tickers used before this module; null while nothing has been replaced. */
    private @Nullable NameResolverApi previous;

    public NamebookModule() {
    }

    @Override
    public void initialize(@NotNull TickersPlugin plugin, @NotNull Path dataFolder) {
        super.initialize(plugin, dataFolder);
        if (!plugin.getServer().getPluginManager().isPluginEnabled("Namebook")) {
            plugin.getLogger().info("Namebook is not installed; names come from the players Tickers has seen join.");
            return;
        }
        try {
            // Every Namebook type lives in the binding, so this class loads without Namebook.
            Optional<NameResolverApi> resolver = NamebookBinding.find(plugin.getServer().getServicesManager());
            if (resolver.isEmpty()) {
                plugin.getLogger().warning("Namebook is enabled but offers no name service; not using it.");
                return;
            }
            this.previous = plugin.api().replaceNames(resolver.get());
            plugin.getLogger().info("Names are looked up through Namebook.");
        } catch (LinkageError error) {
            plugin.getLogger().log(Level.SEVERE,
                    "Namebook is enabled but its classes are not reachable from this module.", error);
        }
    }

    @Override
    public void shutdown(@NotNull TickersPlugin plugin) {
        NameResolverApi before = this.previous;
        if (before != null) {
            plugin.api().replaceNames(before);
            this.previous = null;
        }
        super.shutdown(plugin);
    }
}
