package com.minecraftcitiesnetwork.tickers.network;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.event.PointsEarnedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketCancelledEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClaimedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketClosedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketDroppedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketOpenedEvent;
import com.minecraftcitiesnetwork.tickers.api.event.TicketRejectedEvent;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * Turns a ticket event into what this server's players see and hear, then fires the matching
 * api event. It runs on every server for every event, and each server serves only its own
 * players, so every player is told once wherever they are.
 *
 * <p>The player a ticket is about, such as a reported player, is never sent anything.
 */
public final class EventDelivery {

    private final LocalPlayers players;
    private final MessageContainer messages;
    private final NameResolver names;
    private final AtomicReference<TicketSettings> settings;
    private final Function<String, Component> categoryLabel;
    private final Consumer<TicketEvent> firer;
    private final String serverId;
    private final Executor mainThread;

    /**
     * @param categoryLabel how a category id is shown, in its own colour
     * @param firer         fires an api event; {@code Bukkit.getPluginManager()::callEvent} in production
     */
    public EventDelivery(@NotNull LocalPlayers players, @NotNull MessageContainer messages,
                         @NotNull NameResolver names, @NotNull AtomicReference<TicketSettings> settings,
                         @NotNull Function<String, Component> categoryLabel, @NotNull Consumer<TicketEvent> firer,
                         @NotNull String serverId, @NotNull Executor mainThread) {
        this.players = players;
        this.messages = messages;
        this.names = names;
        this.settings = settings;
        this.categoryLabel = categoryLabel;
        this.firer = firer;
        this.serverId = serverId;
        this.mainThread = mainThread;
    }

    /** Looks up the names the event needs, then delivers on the main thread. Safe from any thread. */
    public void deliver(@NotNull TicketEventMessage message) {
        Set<UUID> toResolve = new HashSet<>();
        toResolve.add(message.ticket().owner());
        message.ticket().lead().ifPresent(toResolve::add);
        reported(message).ifPresent(toResolve::add);
        this.names.namesOf(toResolve).thenAcceptAsync(resolved -> deliverNow(message, resolved), this.mainThread);
    }

    private void deliverNow(@NotNull TicketEventMessage message, @NotNull Map<UUID, Optional<String>> resolved) {
        Ticket ticket = message.ticket();
        boolean local = message.originServer().equals(this.serverId);
        String ownerName = message.actor().filter(ticket.owner()::equals).flatMap(actor -> message.actorName())
                .orElseGet(() -> Names.display(ticket.owner(), resolved));
        // The acting staff member: their name travels with the event, since they were online there.
        String staffName = message.actorName().orElseGet(() -> ticket.lead()
                .map(lead -> Names.display(lead, resolved)).orElse(""));
        String waiting = String.valueOf(message.waitingCount());
        switch (message.type()) {
            case OPENED -> {
                Component alert = this.messages.messageFor(MessageKeys.ALERT_OPENED,
                        MessageContainer.value("owner", ownerName),
                        MessageContainer.markup("category", this.categoryLabel.apply(ticket.category())),
                        MessageContainer.value("waiting", waiting),
                        MessageContainer.markup("details", details(message, resolved)));
                String sound = this.settings.get().newTicketSound();
                for (UUID staff : localStaffExcept(ticket.owner())) {
                    send(staff, alert);
                    if (!sound.isEmpty()) {
                        this.players.playSound(staff, sound);
                    }
                }
                this.firer.accept(new TicketOpenedEvent(ticket, message.actor(), local));
            }
            case CLAIMED -> {
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_CLAIMED_OWNER,
                        MessageContainer.value("staff", staffName)));
                Component alert = this.messages.messageFor(MessageKeys.ALERT_CLAIMED_STAFF,
                        MessageContainer.value("staff", staffName), MessageContainer.value("owner", ownerName),
                        MessageContainer.value("waiting", waiting));
                // The claimer already has their own reply, and the owner their own message.
                for (UUID staff : localStaffExcept(ticket.owner())) {
                    if (!message.actor().map(staff::equals).orElse(false)) {
                        send(staff, alert);
                    }
                }
                this.firer.accept(new TicketClaimedEvent(ticket, message.actor(), local));
            }
            case REJECTED -> {
                String reason = message.data().getOrDefault(TicketEventMessage.REASON, "");
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_REJECTED_OWNER,
                        MessageContainer.value("reason", reason)));
                this.firer.accept(new TicketRejectedEvent(ticket, message.actor(), local, reason));
            }
            case DROPPED -> {
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_DROPPED_OWNER,
                        MessageContainer.value("staff", staffName)));
                this.firer.accept(new TicketDroppedEvent(ticket, message.actor(), local));
            }
            case CLOSED -> {
                send(ticket.owner(), this.messages.messageFor(MessageKeys.ALERT_CLOSED_OWNER,
                        MessageContainer.value("staff", staffName)));
                this.firer.accept(new TicketClosedEvent(ticket, message.actor(), local));
            }
            case CANCELLED -> this.firer.accept(new TicketCancelledEvent(ticket, message.actor(), local));
            case POINTS_EARNED -> {
                UUID earner = UUID.fromString(message.data().get(TicketEventMessage.STAFF));
                String points = message.data().getOrDefault(TicketEventMessage.POINTS, "0");
                String balance = message.data().getOrDefault(TicketEventMessage.BALANCE, "0");
                send(earner, this.messages.messageFor(MessageKeys.POINTS_EARNED,
                        MessageContainer.value("points", points), MessageContainer.value("balance", balance)));
                this.firer.accept(new PointsEarnedEvent(ticket, local, earner, Long.parseLong(points),
                        Long.parseLong(balance)));
            }
        }
    }

    /** The description as plain text, plus what the ticket's type adds, such as who was reported. */
    private @NotNull Component details(@NotNull TicketEventMessage message,
                                       @NotNull Map<UUID, Optional<String>> resolved) {
        // Component.text never parses its content, so whatever a player typed is shown as typed.
        Component details = Component.text(message.ticket().description());
        Optional<UUID> reported = reported(message);
        if (reported.isPresent()) {
            Component line = this.messages.messageFor(MessageKeys.REPORT_REPORTED_LINE,
                    MessageContainer.value("reported", Names.display(reported.get(), resolved)));
            details = message.ticket().description().isEmpty() ? line
                    : details.append(Component.newline()).append(line);
        }
        return details;
    }

    private static @NotNull Optional<UUID> reported(@NotNull TicketEventMessage message) {
        return Optional.ofNullable(message.data().get(ReportType.REPORTED_FIELD)).map(UUID::fromString);
    }

    private @NotNull Set<UUID> localStaffExcept(@NotNull UUID excluded) {
        Set<UUID> staff = new HashSet<>();
        for (UUID player : this.players.online()) {
            if (!player.equals(excluded) && this.players.hasPermission(player, Permissions.STAFF)) {
                staff.add(player);
            }
        }
        return staff;
    }

    private void send(@NotNull UUID player, @NotNull Component message) {
        this.players.audience(player).ifPresent(audience -> audience.sendMessage(message));
    }
}
