package com.minecraftcitiesnetwork.tickers.chat;

import com.minecraftcitiesnetwork.tickers.api.TicketMembers;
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
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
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

    private final MemberLookups lookups;
    private final ChatSwitcher switcher;
    private final Executor mainThread;
    private final Logger logger;
    /** Counts lookups as they are started. Main thread only, like everything here. */
    private long started;
    /** How many lookups have not answered yet. */
    private int inTheAir;
    /** For each ticket, the number of its newest lookup that has answered or failed. */
    private final Map<Long, Long> newestBack = new HashMap<>();

    public MembershipListener(@NotNull MemberLookups lookups, @NotNull ChatSwitcher switcher,
                              @NotNull Executor mainThread, @NotNull Logger logger) {
        this.lookups = lookups;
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
        long number = begin();
        this.lookups.ofPlayer(player).whenCompleteAsync((members, thrown) -> {
            if (thrown != null) {
                failed(thrown);
            } else {
                members.ifPresent(found -> applyIfNewest(found.ticketId(), number, members));
            }
            end();
        }, this.mainThread);
    }

    private void sync(@NotNull TicketEvent event) {
        lookUp(event.ticket().id(), true);
    }

    /** @param again whether to look once more if this lookup fails */
    private void lookUp(long ticketId, boolean again) {
        long number = begin();
        this.lookups.ofTicket(ticketId).whenCompleteAsync((members, thrown) -> {
            if (thrown == null) {
                applyIfNewest(ticketId, number, members);
            } else {
                failed(thrown);
                // An older answer still on its way is older than the change this lookup was for.
                this.newestBack.merge(ticketId, number, Math::max);
                if (again) {
                    // What is in force may be out of date, and no other event may come to correct it.
                    lookUp(ticketId, false);
                }
            }
            end();
        }, this.mainThread);
    }

    private long begin() {
        this.inTheAir++;
        return ++this.started;
    }

    private void end() {
        this.inTheAir--;
        if (this.inTheAir == 0) {
            // Nothing older can arrive any more, so there is nothing left to compare against.
            this.newestBack.clear();
        }
    }

    /**
     * Applies a lookup's answer unless a lookup started later is already back. Lookups run side
     * by side and answer in any order, and one that started later read the database later: an
     * older answer arriving last would put back members a newer one had removed, and leave them in
     * the chat of a finished ticket.
     */
    private void applyIfNewest(long ticketId, long number, @NotNull Optional<TicketMembers> members) {
        if (number < this.newestBack.getOrDefault(ticketId, 0L)) {
            return;
        }
        this.newestBack.put(ticketId, number);
        this.switcher.sync(ticketId, members);
    }

    /** How many tickets it is keeping a number for. */
    int remembered() {
        return this.newestBack.size();
    }

    private void failed(@NotNull Throwable thrown) {
        this.logger.log(Level.WARNING, "Could not bring ticket chat in line with a ticket.", thrown);
    }
}
