package com.minecraftcitiesnetwork.tickers.player;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.command.TicketReplies;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.name.Names;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * What happens to a staff member in the world when they start or stop handling a ticket: their
 * effects, going to the ticket's owner, and the offer to go back afterwards. Server-only, so it
 * holds no rules of its own; the rules are in {@link StaffEffects}, {@link Mover} and
 * {@link ReturnService}. Main thread only.
 */
public final class Handling {

    private final StaffEffects effects;
    private final Mover mover;
    private final ReturnService returns;
    private final NameResolver names;
    private final TicketReplies replies;
    private final AtomicReference<TicketSettings> settings;
    private final Executor mainThread;
    private final Logger logger;

    public Handling(@NotNull StaffEffects effects, @NotNull Mover mover, @NotNull ReturnService returns,
                    @NotNull NameResolver names, @NotNull TicketReplies replies,
                    @NotNull AtomicReference<TicketSettings> settings, @NotNull Executor mainThread,
                    @NotNull Logger logger) {
        this.effects = effects;
        this.mover = mover;
        this.returns = returns;
        this.names = names;
        this.replies = replies;
        this.settings = settings;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    /** Called on the staff member's server once they have claimed a ticket. */
    public void started(@NotNull Player staff, @NotNull Ticket ticket) {
        this.effects.startHandling(currentState(staff));
        // A place saved for an earlier ticket is not where they will want to go back to after this one.
        this.returns.forget(staff.getUniqueId()).thenRunAsync(() -> {
            if (staff.isOnline() && this.settings.get().autoTeleport()) {
                goToOwner(staff, ticket);
            }
        }, this.mainThread).exceptionally(thrown -> failed("forget an old return point", thrown));
    }

    /** Called on the staff member's server once they are handed a ticket or join one as a helper. */
    public void joined(@NotNull Player staff, @NotNull Ticket ticket) {
        this.effects.startHandling(currentState(staff));
        if (this.settings.get().autoTeleport()) {
            goToOwner(staff, ticket);
        }
    }

    /**
     * What events and commands do to the effects of staff on this server. It is the only way to
     * end someone's effects, because it first reads whether they still handle another ticket.
     *
     * @param handlingNow what a staff member is handling, read from the database
     */
    public @NotNull EventEffects eventEffects(
            @NotNull Function<UUID, CompletableFuture<Optional<Ticket>>> handlingNow, @NotNull Server server) {
        return new EventEffects(handlingNow, this.mainThread,
                (staff, ticket) -> Optional.ofNullable(server.getPlayer(staff))
                        .ifPresent(player -> joined(player, ticket)),
                released -> Optional.ofNullable(server.getPlayer(released)).ifPresent(this::stopped),
                this.logger);
    }

    /** Called on the staff member's server once they stop handling a ticket. */
    private void stopped(@NotNull Player staff) {
        this.effects.stopHandling(currentState(staff));
        // They are offered the way back, never moved: they may want to stay where the ticket took them.
        this.returns.hasReturnPoint(staff.getUniqueId()).thenAcceptAsync(has -> {
            if (has) {
                send(staff, this.replies.message(MessageKeys.HANDLING_RETURN_OFFER));
            }
        }, this.mainThread).exceptionally(thrown -> failed("look for a return point", thrown));
    }

    public void toggleFlight(@NotNull Player staff) {
        this.effects.toggleFlight(currentState(staff));
    }

    /** Takes the staff member to the ticket's owner, on whichever server the owner is. */
    public void goToOwner(@NotNull Player staff, @NotNull Ticket ticket) {
        UUID owner = ticket.owner();
        this.mover.moveTo(staff.getUniqueId(), owner, ticket.id())
                // The name is only for the reply: a failed lookup must not turn a move that worked into an error.
                .thenCombine(this.names.namesOf(List.of(owner)).exceptionally(thrown -> Map.of()),
                        (result, resolved) -> this.replies.moved(result, Names.display(owner, resolved)))
                .thenAcceptAsync(message -> send(staff, message), this.mainThread)
                .exceptionally(thrown -> failed("take a staff member to a ticket's owner", thrown));
    }

    /** Takes the staff member back to where they were before a ticket moved them. */
    public void goBack(@NotNull Player staff) {
        this.returns.returnBack(staff.getUniqueId())
                .thenAcceptAsync(result -> send(staff, this.replies.returned(result)), this.mainThread)
                .exceptionally(thrown -> failed("take a staff member back", thrown));
    }

    private static void send(@NotNull Player staff, @NotNull Component message) {
        current(staff).sendMessage(message);
    }

    /**
     * The player as they are now. These methods are reached after a lookup, and a staff member who
     * left and came back in the meantime is a new player object: the ticket is still theirs, so
     * the effects belong on that one. If they have not come back, it is the object given, which
     * {@link StaffEffects} recognises as gone.
     */
    private static @NotNull Player current(@NotNull Player staff) {
        Player now = staff.getServer().getPlayer(staff.getUniqueId());
        return now == null ? staff : now;
    }

    private static @NotNull PlayerState currentState(@NotNull Player staff) {
        return new BukkitPlayerState(current(staff));
    }

    private Void failed(@NotNull String what, @NotNull Throwable thrown) {
        LoggedTasks.logUnlessLogged(this.logger, what, thrown);
        return null;
    }
}
