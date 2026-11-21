package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.TicketsApi;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketDroppedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEscalatedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHelperJoinedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketHelperLeftEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRemovedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRequeuedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketTransferredEvent;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.jetbrains.annotations.NotNull;

/**
 * Keeps ticket chat in step with tickets. Whatever happened, the ticket's members are read
 * again and the chat is brought in line, so there is one path instead of one per event.
 */
public final class MembershipListener implements Listener {

    private final TicketsApi api;
    private final ChatSwitcher switcher;
    private final Executor mainThread;
    private final Logger logger;

    public MembershipListener(@NotNull TicketsApi api, @NotNull ChatSwitcher switcher, @NotNull Executor mainThread,
                              @NotNull Logger logger) {
        this.api = api;
        this.switcher = switcher;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClaimed(@NotNull TicketClaimedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onTransferred(@NotNull TicketTransferredEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onEscalated(@NotNull TicketEscalatedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHelperJoined(@NotNull TicketHelperJoinedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onHelperLeft(@NotNull TicketHelperLeftEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onClosed(@NotNull TicketClosedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onDropped(@NotNull TicketDroppedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRemoved(@NotNull TicketRemovedEvent event) {
        sync(event);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onRequeued(@NotNull TicketRequeuedEvent event) {
        sync(event);
    }

    /** A member who changes server arrives somewhere that may not know their ticket yet. */
    @EventHandler
    public void onJoin(@NotNull PlayerJoinEvent event) {
        seed(event.getPlayer().getUniqueId());
    }

    /** Learns the ticket a player on this server is part of, if any. */
    public void seed(@NotNull UUID player) {
        this.api.membersOf(player).thenAcceptAsync(members -> members.ifPresent(
                found -> this.switcher.sync(found.ticketId(), members)), this.mainThread)
                .exceptionally(this::failed);
    }

    private void sync(@NotNull TicketEvent event) {
        long ticketId = event.ticket().id();
        this.api.membersOfTicket(ticketId)
                .thenAcceptAsync(members -> this.switcher.sync(ticketId, members), this.mainThread)
                .exceptionally(this::failed);
    }

    private Void failed(@NotNull Throwable thrown) {
        this.logger.log(Level.WARNING, "Could not bring ticket chat in line with a ticket.", thrown);
        return null;
    }
}
