package com.minecraftcitiesnetwork.tickers.fireworks;

import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.jetbrains.annotations.NotNull;

/**
 * A firework for each staff member credited with resolving a ticket. The event reaches every
 * server; each shows it only for the credited staff who are on it.
 */
public final class FireworkListener implements Listener {

    private final Plugin plugin;
    private final FireworkShow show;
    private final AtomicReference<FireworkSettings> settings;

    public FireworkListener(@NotNull Plugin plugin, @NotNull FireworkShow show,
                            @NotNull AtomicReference<FireworkSettings> settings) {
        this.plugin = plugin;
        this.show = show;
        this.settings = settings;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClosed(@NotNull TicketClosedEvent event) {
        FireworkSettings current = this.settings.get();
        for (UUID credited : event.credited()) {
            Player staff = this.plugin.getServer().getPlayer(credited);
            if (staff == null) {
                continue;
            }
            Location at = staff.getLocation();
            double reach = (double) current.viewDistance() * current.viewDistance();
            List<Player> viewers = new ArrayList<>();
            for (Player nearby : staff.getWorld().getPlayers()) {
                if (nearby.getLocation().distanceSquared(at) <= reach) {
                    viewers.add(nearby);
                }
            }
            Runnable explode = this.show.launch(at, viewers, current);
            this.plugin.getServer().getScheduler().runTaskLater(this.plugin, explode, current.flightTicks());
        }
    }
}
