package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.command.Permissions;
import com.minecraftcitiesnetwork.tickers.command.TicketReplies;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.player.Handling;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.TicketDetails;
import com.minecraftcitiesnetwork.tickers.ticket.TicketService;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The staff queue dialog, the view of one ticket, and the reject dialog. Server-only. Buttons
 * act on a ticket id, so a ticket that changed since the dialog was drawn is caught by the
 * service's conditional update and the staff member is told what it is now.
 */
public final class QueueDialogs {

    private final DialogRenderer renderer;
    private final QueuePageBuilder queueBuilder;
    private final RejectBuilder rejectBuilder;
    private final TicketService service;
    private final TicketDetails details;
    private final NameResolver names;
    private final TicketReplies replies;
    private final Handling handling;
    private final MessageContainer messages;
    private final AtomicReference<HelpMenuSettings> menu;
    private final AtomicReference<TicketSettings> settings;
    private final Executor mainThread;
    private final Logger logger;

    public QueueDialogs(@NotNull DialogRenderer renderer, @NotNull QueuePageBuilder queueBuilder,
                        @NotNull RejectBuilder rejectBuilder, @NotNull TicketService service,
                        @NotNull TicketDetails details, @NotNull NameResolver names, @NotNull TicketReplies replies,
                        @NotNull Handling handling, @NotNull MessageContainer messages,
                        @NotNull AtomicReference<HelpMenuSettings> menu,
                        @NotNull AtomicReference<TicketSettings> settings, @NotNull Executor mainThread,
            @NotNull Logger logger) {
        this.logger = logger;
        this.renderer = renderer;
        this.queueBuilder = queueBuilder;
        this.rejectBuilder = rejectBuilder;
        this.service = service;
        this.details = details;
        this.names = names;
        this.replies = replies;
        this.handling = handling;
        this.messages = messages;
        this.menu = menu;
        this.settings = settings;
        this.mainThread = mainThread;
    }

    public void openQueue(@NotNull Player staff, int page, @NotNull Optional<String> category) {
        this.service.queue(page, category, Optional.empty())
                .thenCompose(queue -> this.names.namesOf(queue.entries().stream()
                                .map(entry -> entry.ticket().owner()).toList())
                        .thenApply(resolved -> this.queueBuilder.build(queue, resolved, this.menu.get(),
                                this.settings.get())))
                .thenAcceptAsync(model -> {
                    if (staff.isOnline()) {
                        staff.showDialog(this.renderer.queuePage(model, this::openTicket,
                                (viewer, newPage) -> openQueue(viewer, newPage, category)));
                    }
                }, this.mainThread)
                .exceptionally(thrown -> failed(staff, thrown));
    }

    private void openTicket(@NotNull Player staff, long ticketId) {
        this.service.ticket(ticketId).thenCompose(found -> {
            if (found.isEmpty()) {
                return CompletableFuture.<Runnable>completedFuture(() -> openQueue(staff, 1, Optional.empty()));
            }
            Ticket ticket = found.get();
            return this.details.of(ticket).thenCompose(typeData -> {
                Set<UUID> toResolve = new HashSet<>();
                toResolve.add(ticket.owner());
                Optional.ofNullable(typeData.get(ReportType.REPORTED_FIELD)).map(UUID::fromString)
                        .ifPresent(toResolve::add);
                return this.names.namesOf(toResolve).thenApply(resolved -> (Runnable) () -> {
                    List<Component> lines = this.replies.info(ticket, resolved, typeData);
                    boolean waiting = ticket.stage() == TicketStage.WAITING;
                    boolean own = ticket.owner().equals(staff.getUniqueId());
                    Consumer<Player> onClaim = waiting && !own && staff.hasPermission(Permissions.SELECT)
                            ? viewer -> claim(viewer, ticketId) : null;
                    Consumer<Player> onReject = waiting && staff.hasPermission(Permissions.REJECT)
                            ? viewer -> openReject(viewer, ticketId) : null;
                    staff.showDialog(this.renderer.ticketDetail(lines.getFirst(), lines.subList(1, lines.size()),
                            onClaim, onReject, viewer -> openQueue(viewer, 1, Optional.empty())));
                });
            });
        }).thenAcceptAsync(show -> {
            if (staff.isOnline()) {
                show.run();
            }
        }, this.mainThread).exceptionally(thrown -> failed(staff, thrown));
    }

    private void claim(@NotNull Player staff, long ticketId) {
        this.service.claim(ticketId, staff.getUniqueId(), staff.getName())
                .thenCompose(result -> {
                    List<UUID> owner = result instanceof ClaimResult.Claimed claimed
                            ? List.of(claimed.ticket().owner()) : List.of();
                    return this.names.namesOf(owner).thenApply(resolved -> (Runnable) () -> {
                        staff.sendMessage(this.replies.claim(result, resolved));
                        if (result instanceof ClaimResult.Claimed claimed) {
                            this.handling.started(staff, claimed.ticket());
                        }
                    });
                })
                .thenAcceptAsync(reply -> {
                    if (staff.isOnline()) {
                        reply.run();
                    }
                }, this.mainThread)
                .exceptionally(thrown -> failed(staff, thrown));
    }

    /** Opens the reject dialog for a ticket. Also used by /ticket reject with no reason. */
    public void openReject(@NotNull Player staff, long ticketId) {
        RejectModel model = this.rejectBuilder.build(ticketId, this.settings.get());
        staff.showDialog(this.renderer.reject(model, (viewer, reason) -> reject(viewer, ticketId, reason),
                viewer -> openTicket(viewer, ticketId)));
    }

    private void reject(@NotNull Player staff, long ticketId, @NotNull String reason) {
        String trimmed = reason.trim();
        if (trimmed.isEmpty()) {
            // The custom-reason button was pressed with nothing typed.
            openReject(staff, ticketId);
            return;
        }
        this.service.reject(ticketId, Optional.of(staff.getUniqueId()), staff.getName(), trimmed)
                .thenCompose(result -> this.service.ticket(ticketId)
                        .thenCompose(ticket -> this.names.namesOf(ticket.map(Ticket::owner).map(List::of).orElse(List.of())))
                        .thenApply(resolved -> this.replies.reject(result, resolved)))
                .thenAcceptAsync(reply -> {
                    if (staff.isOnline()) {
                        staff.sendMessage(reply);
                    }
                }, this.mainThread)
                .exceptionally(thrown -> failed(staff, thrown));
    }

    private Void failed(@NotNull Player staff, @NotNull Throwable thrown) {
        LoggedTasks.logUnlessLogged(this.logger, "finish what a player asked for in a dialog", thrown);
        this.mainThread.execute(() -> {
            if (staff.isOnline()) {
                staff.sendMessage(this.messages.messageFor(MessageKeys.COMMON_ERROR));
            }
        });
        return null;
    }
}
