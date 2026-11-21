package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.network.Presence;
import com.minecraftcitiesnetwork.tickers.network.PresenceEntry;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * What happens to a staff member in the world when they start or stop handling a ticket: their
 * effects, and going to the ticket's owner. Server-only, so it holds no rules of its own; the
 * rules are in {@link StaffEffects}. Main thread only.
 */
public final class Handling {

    private final StaffEffects effects;
    private final Presence presence;
    private final NameResolver names;
    private final MessageContainer messages;
    private final AtomicReference<TicketSettings> settings;
    private final Executor ioExecutor;
    private final Executor mainThread;
    private final Logger logger;

    public Handling(@NotNull StaffEffects effects, @NotNull Presence presence, @NotNull NameResolver names,
                    @NotNull MessageContainer messages, @NotNull AtomicReference<TicketSettings> settings,
                    @NotNull Executor ioExecutor, @NotNull Executor mainThread, @NotNull Logger logger) {
        this.effects = effects;
        this.presence = presence;
        this.names = names;
        this.messages = messages;
        this.settings = settings;
        this.ioExecutor = ioExecutor;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    /** Called on the staff member's server once they have claimed a ticket. */
    public void started(@NotNull Player staff, @NotNull Ticket ticket) {
        this.effects.startHandling(staff.getUniqueId(), new BukkitPlayerState(staff));
        if (this.settings.get().autoTeleport()) {
            goToOwner(staff, ticket);
        }
    }

    /** Called on the staff member's server once they stop handling a ticket. */
    public void stopped(@NotNull Player staff) {
        this.effects.stopHandling(staff.getUniqueId(), new BukkitPlayerState(staff));
    }

    public void toggleFlight(@NotNull Player staff) {
        this.effects.toggleFlight(staff.getUniqueId(), new BukkitPlayerState(staff));
    }

    /**
     * Takes the staff member to the ticket's owner when they are on this server. Otherwise says
     * which server the owner is on, or that they are offline.
     */
    public void goToOwner(@NotNull Player staff, @NotNull Ticket ticket) {
        Player owner = staff.getServer().getPlayer(ticket.owner());
        if (owner != null) {
            staff.teleportAsync(owner.getLocation());
            staff.sendMessage(this.messages.messageFor(MessageKeys.HANDLING_TELEPORTED,
                    MessageContainer.value("owner", owner.getName())));
            return;
        }
        CompletableFuture<Optional<PresenceEntry>> where =
                CompletableFuture.supplyAsync(() -> this.presence.of(ticket.owner()), this.ioExecutor);
        where.thenCombine(this.names.namesOf(List.of(ticket.owner())), (entry, resolved) -> {
            String ownerName = Names.display(ticket.owner(), resolved);
            return entry.map(present -> this.messages.messageFor(MessageKeys.CLAIM_OWNER_ELSEWHERE,
                            MessageContainer.value("owner", ownerName),
                            MessageContainer.value("server", present.server())))
                    .orElseGet(() -> this.messages.messageFor(MessageKeys.CLAIM_OWNER_OFFLINE,
                            MessageContainer.value("owner", ownerName)));
        }).thenAcceptAsync(message -> {
            if (staff.isOnline()) {
                staff.sendMessage(message);
            }
        }, this.mainThread).exceptionally(thrown -> {
            this.logger.log(Level.SEVERE, "Could not find where a ticket's owner is.", thrown);
            return null;
        });
    }
}
