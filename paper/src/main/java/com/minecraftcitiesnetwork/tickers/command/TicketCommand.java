package com.minecraftcitiesnetwork.tickers.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.dialog.HelpMenuDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.QueueDialogs;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.player.Handling;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.NextResult;
import com.minecraftcitiesnetwork.tickers.ticket.SelectResult;
import com.minecraftcitiesnetwork.tickers.ticket.StatusResult;
import com.minecraftcitiesnetwork.tickers.ticket.TicketDetails;
import com.minecraftcitiesnetwork.tickers.ticket.TicketService;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * /ticket, with the alias /tickets. The class holds no state, so nothing is re-registered on
 * reload. Each handler reads what it needs from the sender on the main thread, lets the service
 * work off it, and replies back on it. There is no "create" subcommand on purpose: a ticket is
 * opened only through the help menu's dialogs.
 */
@SuppressWarnings("UnstableApiUsage")
public final class TicketCommand {

    public static final String DESCRIPTION = "Open the help menu, or manage support tickets";
    public static final String ALIAS = "tickets";

    private static final String PAGE = "page";
    private static final String CATEGORY = "category";
    private static final String PLAYER = "player";
    private static final String REASON = "reason";
    private static final String CONSOLE_NAME = "Console";

    private TicketCommand() {
    }

    /**
     * What the command needs.
     *
     * @param reload  reloads settings and messages off the main thread; true when everything loaded
     * @param version the plugin's version
     * @param authors the plugin's authors, already joined for display
     */
    public record Dependencies(@NotNull TicketService service, @NotNull TicketDetails details,
                               @NotNull TicketReplies replies, @NotNull HelpMenuDialogs menus,
                               @NotNull QueueDialogs queues, @NotNull Handling handling, @NotNull NameResolver names,
                               @NotNull Supplier<CompletableFuture<Boolean>> reload, @NotNull String version,
                               @NotNull String authors, @NotNull Executor mainThread) {
    }

    public static @NotNull LiteralCommandNode<CommandSourceStack> create(@NotNull Dependencies deps) {
        return Commands.literal("ticket")
                .executes(context -> root(deps, context))
                .then(Commands.literal("report").requires(has(Permissions.REPORT))
                        .executes(context -> player(deps, context, player ->
                                deps.menus().openForm(player, ReportType.ID, ReportType.ID))))
                .then(Commands.literal("cancel").requires(has(Permissions.CANCEL))
                        .executes(context -> player(deps, context, player -> reply(deps, player,
                                deps.service().cancel(player.getUniqueId(), player.getName())
                                        .thenApply(deps.replies()::cancel)))))
                .then(Commands.literal("status").requires(has(Permissions.STATUS))
                        .executes(context -> player(deps, context, player -> status(deps, player))))
                .then(Commands.literal("stats").requires(has(Permissions.STATS))
                        .executes(context -> lines(deps, sender(context),
                                deps.service().stats().thenApply(deps.replies()::stats))))
                .then(Commands.literal("list").requires(has(Permissions.LIST))
                        .executes(context -> list(deps, context, 1, Optional.empty()))
                        .then(Commands.argument(PAGE, IntegerArgumentType.integer(1))
                                .executes(context -> list(deps, context, IntegerArgumentType.getInteger(context, PAGE),
                                        Optional.empty()))
                                .then(Commands.argument(CATEGORY, StringArgumentType.word())
                                        .executes(context -> list(deps, context,
                                                IntegerArgumentType.getInteger(context, PAGE),
                                                Optional.of(StringArgumentType.getString(context, CATEGORY)))))))
                .then(Commands.literal("next").requires(has(Permissions.NEXT))
                        .executes(context -> player(deps, context, player -> next(deps, player, Optional.empty())))
                        .then(Commands.argument(CATEGORY, StringArgumentType.word())
                                .executes(context -> player(deps, context, player -> next(deps, player,
                                        Optional.of(StringArgumentType.getString(context, CATEGORY)))))))
                .then(Commands.literal("select").requires(has(Permissions.SELECT))
                        .then(Commands.argument(PLAYER, StringArgumentType.word())
                                .executes(context -> player(deps, context, player -> select(deps, player,
                                        StringArgumentType.getString(context, PLAYER))))))
                .then(Commands.literal("info").requires(has(Permissions.INFO))
                        .executes(context -> player(deps, context, player -> info(deps, player))))
                .then(Commands.literal("tp").requires(has(Permissions.TP))
                        .executes(context -> player(deps, context, player -> handled(deps, player,
                                ticket -> deps.handling().goToOwner(player, ticket)))))
                .then(Commands.literal("fly").requires(has(Permissions.FLY))
                        .executes(context -> player(deps, context, deps.handling()::toggleFlight)))
                .then(Commands.literal("drop").requires(has(Permissions.DROP))
                        .executes(context -> player(deps, context, player -> finish(deps, player, true))))
                .then(Commands.literal("close").requires(has(Permissions.CLOSE))
                        .executes(context -> player(deps, context, player -> finish(deps, player, false))))
                .then(Commands.literal("reject").requires(has(Permissions.REJECT))
                        .then(Commands.argument(PLAYER, StringArgumentType.word())
                                .executes(context -> reject(deps, context, Optional.empty()))
                                .then(Commands.argument(REASON, StringArgumentType.greedyString())
                                        .executes(context -> reject(deps, context,
                                                Optional.of(StringArgumentType.getString(context, REASON)))))))
                .then(Commands.literal("help").requires(has(Permissions.HELP))
                        .executes(context -> help(deps, context)))
                .then(Commands.literal("about").requires(has(Permissions.ABOUT))
                        .executes(context -> {
                            sender(context).sendMessage(deps.replies().about(deps.version(), deps.authors()));
                            return Command.SINGLE_SUCCESS;
                        }))
                .then(Commands.literal("reload").requires(has(Permissions.RELOAD))
                        .executes(context -> reply(deps, sender(context), deps.reload().get().thenApply(loaded ->
                                deps.replies().message(loaded ? MessageKeys.RELOAD_DONE : MessageKeys.RELOAD_FAILED)))))
                .build();
    }

    private static int root(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context) {
        if (sender(context) instanceof Player player && player.hasPermission(Permissions.OPEN)) {
            deps.menus().openMenu(player);
            return Command.SINGLE_SUCCESS;
        }
        return help(deps, context);
    }

    private static int help(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context) {
        CommandSender sender = sender(context);
        deps.replies().help(sender.hasPermission(Permissions.STAFF)).forEach(sender::sendMessage);
        return Command.SINGLE_SUCCESS;
    }

    private static void status(@NotNull Dependencies deps, @NotNull Player player) {
        reply(deps, player, deps.service().status(player.getUniqueId(), player.hasPermission(Permissions.STAFF))
                .thenCompose(result -> {
                    Set<UUID> involved = new HashSet<>();
                    switch (result) {
                        case StatusResult.InProgress inProgress -> involved.add(inProgress.lead());
                        case StatusResult.StaffLeading leading -> involved.add(leading.ticket().owner());
                        case StatusResult.NoTicket ignored -> { }
                        case StatusResult.Waiting ignored -> { }
                        case StatusResult.Other ignored -> { }
                        case StatusResult.StaffIdle ignored -> { }
                    }
                    return deps.names().namesOf(involved).thenApply(names -> deps.replies().status(result, names));
                }));
    }

    private static int list(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context, int page,
                            @NotNull Optional<String> category) {
        CommandSender sender = sender(context);
        if (sender instanceof Player player) {
            deps.queues().openQueue(player, page, category);
            return Command.SINGLE_SUCCESS;
        }
        // The console has no dialogs, so it gets the same queue as chat lines.
        return lines(deps, sender, deps.service().queue(page, category, Optional.empty())
                .thenCompose(queue -> deps.names().namesOf(queue.entries().stream()
                                .map(entry -> entry.ticket().owner()).toList())
                        .thenApply(names -> deps.replies().queue(queue, names))));
    }

    private static void next(@NotNull Dependencies deps, @NotNull Player staff, @NotNull Optional<String> category) {
        deps.service().next(staff.getUniqueId(), staff.getName(), category)
                .thenCompose(result -> {
                    Optional<Ticket> claimed = result instanceof NextResult.Claimed won
                            ? Optional.of(won.ticket()) : Optional.empty();
                    return ownerNames(deps, claimed).thenApply(names -> (Runnable) () -> {
                        staff.sendMessage(deps.replies().next(result, names));
                        claimed.ifPresent(ticket -> deps.handling().started(staff, ticket));
                    });
                })
                .thenAcceptAsync(run -> runIfOnline(staff, run), deps.mainThread())
                .exceptionally(thrown -> failed(deps, staff));
    }

    private static void select(@NotNull Dependencies deps, @NotNull Player staff, @NotNull String ownerName) {
        deps.service().select(staff.getUniqueId(), staff.getName(), ownerName)
                .thenCompose(result -> {
                    Set<UUID> involved = new HashSet<>();
                    Optional<Ticket> claimed = Optional.empty();
                    switch (result) {
                        case SelectResult.Claimed won -> {
                            involved.add(won.ticket().owner());
                            claimed = Optional.of(won.ticket());
                        }
                        case SelectResult.NotWaiting notWaiting -> involved.add(notWaiting.owner());
                        case SelectResult.Refused refused -> involved.add(refused.owner());
                        case SelectResult.UnknownPlayer ignored -> { }
                    }
                    Optional<Ticket> ticket = claimed;
                    return deps.names().namesOf(involved).thenApply(names -> (Runnable) () -> {
                        staff.sendMessage(deps.replies().select(result, names));
                        ticket.ifPresent(won -> deps.handling().started(staff, won));
                    });
                })
                .thenAcceptAsync(run -> runIfOnline(staff, run), deps.mainThread())
                .exceptionally(thrown -> failed(deps, staff));
    }

    private static void info(@NotNull Dependencies deps, @NotNull Player staff) {
        handled(deps, staff, ticket -> lines(deps, staff, deps.details().of(ticket).thenCompose(typeData -> {
            Set<UUID> involved = new HashSet<>();
            involved.add(ticket.owner());
            Optional.ofNullable(typeData.get(ReportType.REPORTED_FIELD)).map(UUID::fromString).ifPresent(involved::add);
            return deps.names().namesOf(involved).thenApply(names -> deps.replies().info(ticket, names, typeData));
        })));
    }

    /** Runs an action on the ticket the staff member is leading, or tells them they lead none. */
    private static void handled(@NotNull Dependencies deps, @NotNull Player staff,
                                @NotNull Consumer<Ticket> action) {
        deps.service().current(staff.getUniqueId())
                .thenAcceptAsync(current -> runIfOnline(staff, () -> {
                    if (current.isEmpty()) {
                        staff.sendMessage(deps.replies().message(MessageKeys.HANDLING_NOT_HANDLING));
                    } else {
                        action.accept(current.get());
                    }
                }), deps.mainThread())
                .exceptionally(thrown -> failed(deps, staff));
    }

    private static void finish(@NotNull Dependencies deps, @NotNull Player staff, boolean drop) {
        CompletableFuture<FinishResult> finishing = drop
                ? deps.service().drop(staff.getUniqueId(), staff.getName())
                : deps.service().close(staff.getUniqueId(), staff.getName());
        finishing.thenCompose(result -> {
                    Optional<Ticket> finished = result instanceof FinishResult.Finished done
                            ? Optional.of(done.ticket()) : Optional.empty();
                    return ownerNames(deps, finished).thenApply(names -> (Runnable) () -> {
                        staff.sendMessage(drop ? deps.replies().drop(result, names) : deps.replies().close(result, names));
                        if (finished.isPresent()) {
                            deps.handling().stopped(staff);
                        }
                    });
                })
                .thenAcceptAsync(run -> runIfOnline(staff, run), deps.mainThread())
                .exceptionally(thrown -> failed(deps, staff));
    }

    private static int reject(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context,
                              @NotNull Optional<String> reason) {
        CommandSender sender = sender(context);
        String ownerName = StringArgumentType.getString(context, PLAYER);
        Optional<UUID> staff = sender instanceof Player player ? Optional.of(player.getUniqueId()) : Optional.empty();
        String staffName = sender instanceof Player player ? player.getName() : CONSOLE_NAME;
        if (reason.isEmpty() && staff.isEmpty()) {
            // The console has no dialog to pick a reason from.
            sender.sendMessage(deps.replies().message(MessageKeys.REJECT_REASON_REQUIRED));
            return Command.SINGLE_SUCCESS;
        }
        deps.names().uuidOf(ownerName).thenCompose(owner -> {
            if (owner.isEmpty()) {
                return CompletableFuture.completedFuture((Runnable) () -> sender.sendMessage(deps.replies().message(
                        MessageKeys.COMMON_UNKNOWN_PLAYER, MessageContainer.value("name", ownerName))));
            }
            return deps.service().waitingTicketOf(owner.get()).thenCompose(waiting -> {
                if (waiting.isEmpty()) {
                    return CompletableFuture.completedFuture((Runnable) () -> sender.sendMessage(deps.replies().message(
                            MessageKeys.REJECT_NOT_WAITING, MessageContainer.value("owner", ownerName))));
                }
                long ticketId = waiting.get().id();
                if (reason.isEmpty()) {
                    return CompletableFuture.completedFuture((Runnable) () -> {
                        if (sender instanceof Player player) {
                            deps.queues().openReject(player, ticketId);
                        }
                    });
                }
                return deps.service().reject(ticketId, staff, staffName, reason.get().trim())
                        .thenCompose(result -> ownerNames(deps, waiting)
                                .thenApply(names -> (Runnable) () ->
                                        sender.sendMessage(deps.replies().reject(result, names))));
            });
        }).thenAcceptAsync(Runnable::run, deps.mainThread()).exceptionally(thrown -> failed(deps, sender));
        return Command.SINGLE_SUCCESS;
    }

    private static @NotNull CompletableFuture<Map<UUID, Optional<String>>> ownerNames(
            @NotNull Dependencies deps, @NotNull Optional<Ticket> ticket) {
        return deps.names().namesOf(ticket.map(Ticket::owner).map(List::of).orElse(List.of()));
    }

    /** Runs a handler for a player, or tells a non-player that only players can do this. */
    private static int player(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context,
                              @NotNull Consumer<Player> handler) {
        if (sender(context) instanceof Player player) {
            handler.accept(player);
        } else {
            sender(context).sendMessage(deps.replies().message(MessageKeys.COMMON_PLAYERS_ONLY));
        }
        return Command.SINGLE_SUCCESS;
    }

    private static int reply(@NotNull Dependencies deps, @NotNull CommandSender sender,
                             @NotNull CompletableFuture<Component> message) {
        return lines(deps, sender, message.thenApply(List::of));
    }

    private static int lines(@NotNull Dependencies deps, @NotNull CommandSender sender,
                             @NotNull CompletableFuture<List<Component>> messages) {
        messages.thenAcceptAsync(lines -> {
            if (!(sender instanceof Player player) || player.isOnline()) {
                lines.forEach(sender::sendMessage);
            }
        }, deps.mainThread()).exceptionally(thrown -> failed(deps, sender));
        return Command.SINGLE_SUCCESS;
    }

    /** The cause is already logged by the service; the sender only learns that something failed. */
    private static Void failed(@NotNull Dependencies deps, @NotNull CommandSender sender) {
        deps.mainThread().execute(() -> sender.sendMessage(deps.replies().message(MessageKeys.COMMON_ERROR)));
        return null;
    }

    private static void runIfOnline(@NotNull Player player, @NotNull Runnable run) {
        if (player.isOnline()) {
            run.run();
        }
    }

    private static @NotNull CommandSender sender(@NotNull CommandContext<CommandSourceStack> context) {
        return context.getSource().getSender();
    }

    private static @NotNull Predicate<CommandSourceStack> has(@NotNull String permission) {
        return source -> source.getSender().hasPermission(permission);
    }
}
