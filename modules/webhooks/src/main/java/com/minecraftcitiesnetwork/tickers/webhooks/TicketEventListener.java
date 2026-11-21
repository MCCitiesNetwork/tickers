package com.minecraftcitiesnetwork.tickers.webhooks;

import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.event.TicketCancelledEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketDroppedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalatedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketOpenedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRejectedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRemovedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketTransferredEvent;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.jetbrains.annotations.NotNull;

/** Turns ticket events into webhook posts. Names are looked up when the event happens, as everywhere else. */
public final class TicketEventListener implements Listener {

    private static final String CONSOLE = "Console";

    private final WebhookDispatcher dispatcher;
    private final NameResolverApi names;
    private final Logger logger;

    public TicketEventListener(@NotNull WebhookDispatcher dispatcher, @NotNull NameResolverApi names,
                               @NotNull Logger logger) {
        this.dispatcher = dispatcher;
        this.names = names;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onOpened(@NotNull TicketOpenedEvent event) {
        post("opened", event, Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClaimed(@NotNull TicketClaimedEvent event) {
        post("claimed", event, Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onCancelled(@NotNull TicketCancelledEvent event) {
        post("cancelled", event, Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRejected(@NotNull TicketRejectedEvent event) {
        post("rejected", event, Map.of("reason", event.reason()), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDropped(@NotNull TicketDroppedEvent event) {
        post("dropped", event, Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClosed(@NotNull TicketClosedEvent event) {
        post("closed", event, Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemoved(@NotNull TicketRemovedEvent event) {
        post("removed", event, Map.of(), Map.of());
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTransferred(@NotNull TicketTransferredEvent event) {
        post("transferred", event, Map.of(), Map.of("from", event.from(), "to", event.to()));
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEscalated(@NotNull TicketEscalatedEvent event) {
        post("escalated", event, Map.of("tier", event.tier()), Map.of("from", event.from(), "to", event.to()));
    }

    /**
     * @param text   placeholder values that are already text
     * @param people placeholder values that are players, shown by their current names
     */
    private void post(@NotNull String name, @NotNull TicketEvent event, @NotNull Map<String, String> text,
                      @NotNull Map<String, UUID> people) {
        if (!event.isLocalOrigin()) {
            return;
        }
        Ticket ticket = event.ticket();
        Set<UUID> involved = new HashSet<>(people.values());
        involved.add(ticket.owner());
        event.actor().ifPresent(involved::add);
        this.names.namesOf(involved).thenAccept(resolved -> {
            Map<String, String> values = new HashMap<>(text);
            values.put("id", String.valueOf(ticket.id()));
            values.put("owner", name(ticket.owner(), resolved));
            values.put("staff", event.actor().map(actor -> name(actor, resolved)).orElse(CONSOLE));
            values.put("category", ticket.category());
            values.put("type", ticket.type());
            values.put("description", ticket.description());
            values.put("server", ticket.originServer());
            people.forEach((key, player) -> values.put(key, name(player, resolved)));
            this.dispatcher.dispatch(name, true, values);
        }).exceptionally(thrown -> {
            this.logger.log(Level.WARNING, "Could not post a ticket event to the webhooks.", thrown);
            return null;
        });
    }

    private static @NotNull String name(@NotNull UUID player, @NotNull Map<UUID, Optional<String>> resolved) {
        return resolved.getOrDefault(player, Optional.empty()).orElseGet(() -> player.toString().substring(0, 8));
    }
}
