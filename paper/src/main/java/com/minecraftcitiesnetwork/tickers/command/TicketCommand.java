package com.minecraftcitiesnetwork.tickers.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.collab.CollaborationService;
import com.minecraftcitiesnetwork.tickers.collab.MentorService;
import com.minecraftcitiesnetwork.tickers.dialog.CollabDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.HelpMenuDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.HistoryDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.MentorDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.QueueDialogs;
import com.minecraftcitiesnetwork.tickers.dialog.ShopDialogs;
import com.minecraftcitiesnetwork.tickers.duty.DutyService;
import com.minecraftcitiesnetwork.tickers.duty.StaffDutyEntry;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.NameResolver;
import com.minecraftcitiesnetwork.tickers.player.EventEffects;
import com.minecraftcitiesnetwork.tickers.player.Handling;
import com.minecraftcitiesnetwork.tickers.shop.LedgerLine;
import com.minecraftcitiesnetwork.tickers.shop.PointsService;
import com.minecraftcitiesnetwork.tickers.stats.StaffStats;
import com.minecraftcitiesnetwork.tickers.stats.StatsService;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.JoinResult;
import com.minecraftcitiesnetwork.tickers.ticket.NextResult;
import com.minecraftcitiesnetwork.tickers.ticket.SelectResult;
import com.minecraftcitiesnetwork.tickers.ticket.StatusResult;
import com.minecraftcitiesnetwork.tickers.ticket.TicketDetails;
import com.minecraftcitiesnetwork.tickers.ticket.TicketService;
import com.minecraftcitiesnetwork.tickers.ticket.TransferResult;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptLine;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptService;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.tree.LiteralCommandNode;
import io.papermc.paper.command.brigadier.CommandSourceStack;
import io.papermc.paper.command.brigadier.Commands;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.BiConsumer;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Stream;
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
    private static final String COUNT = "count";
    private static final int DEFAULT_TOP = 10;
    private static final int MAX_TOP = 50;
    private static final String TICKET = "ticket";
    private static final String STAFF = "staff";
    private static final String MENTOR = "mentor";
    private static final String MENTEE = "mentee";
    private static final String TIME = "time";
    private static final String DURATION = "duration";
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
                               @NotNull String authors, @NotNull Executor mainThread,
                               @NotNull StatsService stats, @NotNull PointsService points,
                               @NotNull StatsReplies statsReplies, @NotNull ShopDialogs shopDialogs,
                               @NotNull HistoryDialogs historyDialogs, @NotNull BooleanSupplier shopEnabled,
                               @NotNull DutyService duty, @NotNull CollaborationService collab,
                               @NotNull MentorService mentors, @NotNull CollabDialogs collabDialogs,
                               @NotNull TranscriptService transcripts, @NotNull MentorDialogs mentorDialogs,
                               @NotNull Logger logger, @NotNull EventEffects effects) {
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
                        .executes(context -> stats(deps, sender(context)))
                        .then(Commands.argument(PLAYER, StringArgumentType.word()).requires(has(Permissions.STATS_OTHERS))
                                .executes(context -> named(deps, context, (target, name) -> lines(deps, sender(context),
                                        deps.stats().staffStats(target).thenApply(stats ->
                                                deps.statsReplies().staffStats(stats, Map.of(target, Optional.of(name)))))))))
                .then(Commands.literal("top").requires(has(Permissions.TOP))
                        .executes(context -> top(deps, sender(context), DEFAULT_TOP))
                        .then(Commands.argument(COUNT, IntegerArgumentType.integer(1, MAX_TOP))
                                .executes(context -> top(deps, sender(context),
                                        IntegerArgumentType.getInteger(context, COUNT)))))
                .then(Commands.literal("history").requires(has(Permissions.HISTORY))
                        .executes(context -> history(deps, sender(context), 1))
                        .then(Commands.argument(PAGE, IntegerArgumentType.integer(1))
                                .executes(context -> history(deps, sender(context),
                                        IntegerArgumentType.getInteger(context, PAGE)))))
                .then(Commands.literal("transcript").requires(has(Permissions.TRANSCRIPT))
                        .then(Commands.argument(TICKET, LongArgumentType.longArg(1))
                                .executes(context -> transcript(deps, context, 1))
                                .then(Commands.argument(PAGE, IntegerArgumentType.integer(1))
                                        .executes(context -> transcript(deps, context,
                                                IntegerArgumentType.getInteger(context, PAGE))))))
                .then(Commands.literal("reset").requires(has(Permissions.RESET))
                        .then(Commands.argument(PLAYER, StringArgumentType.word())
                                .executes(context -> named(deps, context, (target, name) -> {
                                    if (sender(context) instanceof Player player) {
                                        deps.historyDialogs().confirmReset(player, target, name);
                                    } else {
                                        // The console has no dialog to confirm in.
                                        sender(context).sendMessage(deps.statsReplies().resetConfirmNeeded(name));
                                    }
                                }))
                                .then(Commands.literal("confirm")
                                        .executes(context -> named(deps, context, (target, name) -> reply(deps,
                                                sender(context), deps.stats().reset(target, senderId(context))
                                                        .thenApply(done -> deps.statsReplies().resetDone(name))))))))
                .then(Commands.literal("shop").requires(shop(deps, Permissions.SHOP))
                        .executes(context -> player(deps, context, deps.shopDialogs()::open)))
                .then(Commands.literal("points").requires(shop(deps, Permissions.POINTS))
                        .executes(context -> player(deps, context, player -> reply(deps, player,
                                deps.points().balance(player.getUniqueId()).thenApply(deps.statsReplies()::balance))))
                        .then(Commands.literal("log").requires(has(Permissions.POINTS_LOG))
                                .executes(context -> player(deps, context, player -> pointsLog(deps, player,
                                        player.getUniqueId(), player.getName())))
                                .then(Commands.argument(PLAYER, StringArgumentType.word())
                                        .executes(context -> named(deps, context, (target, name) ->
                                                pointsLog(deps, sender(context), target, name)))))
                        .then(Commands.literal("purchases").requires(has(Permissions.POINTS_LOG))
                                .executes(context -> lines(deps, sender(context), deps.points().purchases(1)
                                        .thenCompose(purchases -> deps.names().namesOf(purchases.stream()
                                                        .map(LedgerLine::staff).toList())
                                                .thenApply(names -> deps.statsReplies().purchases(purchases, names))))))
                        .then(Commands.literal("add").requires(has(Permissions.POINTS_ADJUST))
                                .then(adjustArguments(deps, 1)))
                        .then(Commands.literal("remove").requires(has(Permissions.POINTS_ADJUST))
                                .then(adjustArguments(deps, -1)))
                        .then(Commands.argument(PLAYER, StringArgumentType.word())
                                .requires(has(Permissions.POINTS_OTHERS))
                                .executes(context -> named(deps, context, (target, name) -> reply(deps,
                                        sender(context), deps.points().balance(target)
                                                .thenApply(balance -> deps.statsReplies().balanceOf(name, balance)))))))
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
                .then(Commands.literal("return").requires(has(Permissions.RETURN))
                        .executes(context -> player(deps, context, deps.handling()::goBack)))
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
                .then(Commands.literal("transfer").requires(has(Permissions.TRANSFER))
                        .then(Commands.argument(STAFF, StringArgumentType.word())
                                .executes(context -> player(deps, context, player -> named(deps, context, STAFF,
                                        (target, name) -> transfer(deps, player, target, name))))))
                .then(Commands.literal("escalate").requires(has(Permissions.ESCALATE))
                        .executes(context -> player(deps, context, deps.collabDialogs()::openEscalate)))
                .then(Commands.literal("join").requires(has(Permissions.JOIN))
                        .then(Commands.argument(PLAYER, StringArgumentType.word())
                                .executes(context -> player(deps, context, player -> named(deps, context, PLAYER,
                                        (owner, name) -> join(deps, player, owner, name))))))
                .then(Commands.literal("leave").requires(has(Permissions.JOIN))
                        .executes(context -> player(deps, context, player -> leave(deps, player))))
                .then(Commands.literal("mentor").requires(has(Permissions.MENTOR_MANAGE))
                        .executes(context -> player(deps, context, deps.mentorDialogs()::open))
                        .then(Commands.literal("list")
                                .executes(context -> lines(deps, sender(context), deps.mentors().list()
                                        .thenCompose(all -> deps.names().namesOf(all.stream()
                                                        .flatMap(entry -> Stream.of(entry.mentor(), entry.mentee()))
                                                        .toList())
                                                .thenApply(names -> deps.replies().mentorList(all, names))))))
                        .then(Commands.literal("add")
                                .then(Commands.argument(MENTOR, StringArgumentType.word())
                                        .then(Commands.argument(MENTEE, StringArgumentType.word())
                                                .executes(context -> mentor(deps, context, true)))))
                        .then(Commands.literal("remove")
                                .then(Commands.argument(MENTOR, StringArgumentType.word())
                                        .then(Commands.argument(MENTEE, StringArgumentType.word())
                                                .executes(context -> mentor(deps, context, false))))))
                .then(Commands.literal("suspend").requires(has(Permissions.SUSPEND))
                        .executes(context -> player(deps, context, player -> reply(deps, player,
                                deps.service().suspend(player.getUniqueId(), player.getName())
                                        .thenApply(deps.replies()::suspend)))))
                .then(Commands.literal("resume").requires(has(Permissions.SUSPEND))
                        .executes(context -> player(deps, context, player -> reply(deps, player,
                                deps.service().resume(player.getUniqueId(), player.getName())
                                        .thenApply(deps.replies()::resume)))))
                .then(Commands.literal("remove").requires(has(Permissions.REMOVE))
                        .then(Commands.argument(PLAYER, StringArgumentType.word())
                                .executes(context -> named(deps, context, PLAYER, (target, name) -> reply(deps,
                                        sender(context), deps.service().remove(target, senderId(context),
                                                        senderName(context))
                                                .thenApply(removed -> deps.replies().removed(removed, name)))))))
                .then(Commands.literal("duty")
                        .requires(has(Permissions.DUTY).or(has(Permissions.DUTY_LIST)).or(has(Permissions.DUTY_OTHERS)))
                        .then(Commands.literal("on").requires(has(Permissions.DUTY))
                                .executes(context -> player(deps, context, player -> reply(deps, player,
                                        deps.duty().goOn(player.getUniqueId()).thenApply(deps.replies()::duty)))))
                        .then(Commands.literal("list").requires(has(Permissions.DUTY_LIST))
                                .executes(context -> lines(deps, sender(context), deps.duty().list()
                                        .thenCompose(offDuty -> deps.names()
                                                .namesOf(offDuty.stream().map(StaffDutyEntry::staff).toList())
                                                .thenApply(names -> deps.replies().dutyList(offDuty, names))))))
                        .then(Commands.literal("off")
                                // One argument is the sender's own time off; two are a staff member and theirs.
                                .then(Commands.argument(TIME, StringArgumentType.word())
                                        .executes(context -> dutyOff(deps, context))
                                        .then(Commands.argument(DURATION, StringArgumentType.word())
                                                .requires(has(Permissions.DUTY_OTHERS))
                                                .executes(context -> named(deps, context, TIME,
                                                        (target, name) -> reply(deps, sender(context),
                                                                deps.duty().goOff(target, StringArgumentType
                                                                                .getString(context, DURATION), true)
                                                                        .thenApply(result -> deps.replies()
                                                                                .dutyOther(result, name)))))))))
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

    /** /ticket stats: the network-wide counts, and the sender's own numbers when they are staff. */
    private static int stats(@NotNull Dependencies deps, @NotNull CommandSender sender) {
        CompletableFuture<List<Component>> lines = deps.service().stats().thenApply(deps.replies()::stats);
        if (sender instanceof Player player && player.hasPermission(Permissions.STAFF)) {
            UUID staff = player.getUniqueId();
            String name = player.getName();
            lines = lines.thenCombine(deps.stats().staffStats(staff), (network, own) -> {
                List<Component> all = new ArrayList<>(network);
                all.addAll(deps.statsReplies().staffStats(own, Map.of(staff, Optional.of(name))));
                return all;
            });
        }
        return lines(deps, sender, lines);
    }

    private static int top(@NotNull Dependencies deps, @NotNull CommandSender sender, int count) {
        return lines(deps, sender, deps.stats().leaderboard(count).thenCompose(board -> deps.names()
                .namesOf(board.stream().map(StaffStats::staff).toList())
                .thenApply(names -> deps.statsReplies().top(board, names))));
    }

    private static int history(@NotNull Dependencies deps, @NotNull CommandSender sender, int page) {
        if (sender instanceof Player player) {
            deps.historyDialogs().open(player, page);
            return Command.SINGLE_SUCCESS;
        }
        // The console has no dialogs, so it gets the same history as chat lines.
        return lines(deps, sender, deps.stats().history(page).thenCompose(history -> {
            Set<UUID> involved = new HashSet<>();
            history.entries().forEach(entry -> {
                involved.add(entry.ticket().owner());
                entry.finishedBy().ifPresent(involved::add);
            });
            return deps.names().namesOf(involved).thenApply(names -> deps.statsReplies().history(history, names));
        }));
    }

    private static void pointsLog(@NotNull Dependencies deps, @NotNull CommandSender sender, @NotNull UUID staff,
                                  @NotNull String staffName) {
        lines(deps, sender, deps.points().log(staff, 1).thenCompose(log -> deps.names()
                .namesOf(log.stream().flatMap(line -> line.actor().stream()).toList())
                .thenApply(names -> deps.statsReplies().log(log, staffName, names))));
    }

    /** The arguments of /ticket points add and remove: a staff member, an amount and a reason. */
    private static @NotNull RequiredArgumentBuilder<CommandSourceStack, String> adjustArguments(
            @NotNull Dependencies deps, int sign) {
        return Commands.argument(PLAYER, StringArgumentType.word())
                .then(Commands.argument(COUNT, IntegerArgumentType.integer(1))
                        .then(Commands.argument(REASON, StringArgumentType.greedyString())
                                .executes(context -> named(deps, context, (target, name) -> reply(deps,
                                        sender(context), deps.points().adjust(target,
                                                        (long) sign * IntegerArgumentType.getInteger(context, COUNT),
                                                        senderId(context),
                                                        StringArgumentType.getString(context, REASON).trim())
                                                .thenApply(result -> deps.statsReplies().adjust(result, name)))))));
    }

    /**
     * Resolves the PLAYER argument to a player who has joined, then runs the action on the main
     * thread with their UUID and their name as typed. An unknown name gets the usual message.
     */
    private static int named(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context,
                             @NotNull BiConsumer<UUID, String> action) {
        return named(deps, context, PLAYER, action);
    }

    /** The same, for a player's name held in another argument. */
    private static int named(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context,
                             @NotNull String argument, @NotNull BiConsumer<UUID, String> action) {
        CommandSender sender = sender(context);
        String name = StringArgumentType.getString(context, argument);
        deps.names().uuidOf(name).thenAcceptAsync(target -> {
            if (target.isEmpty()) {
                sender.sendMessage(deps.replies().message(MessageKeys.COMMON_UNKNOWN_PLAYER,
                        MessageContainer.value("name", name)));
            } else {
                action.accept(target.get(), name);
            }
        }, deps.mainThread()).exceptionally(thrown -> failed(deps, sender, thrown));
        return Command.SINGLE_SUCCESS;
    }

    private static void transfer(@NotNull Dependencies deps, @NotNull Player lead, @NotNull UUID target,
                                 @NotNull String targetName) {
        deps.collab().transfer(lead.getUniqueId(), lead.getName(), target).thenCompose(result -> {
            Optional<Ticket> handed = result instanceof TransferResult.Transferred transferred
                    ? Optional.of(transferred.ticket()) : Optional.empty();
            return ownerNames(deps, handed).thenApply(names -> (Runnable) () -> {
                lead.sendMessage(deps.replies().transfer(result, targetName, names));
                if (handed.isPresent()) {
                    deps.effects().ended(lead.getUniqueId());
                }
            });
        }).thenAcceptAsync(run -> runIfOnline(lead, run), deps.mainThread())
                .exceptionally(thrown -> failed(deps, lead, thrown));
    }

    private static void join(@NotNull Dependencies deps, @NotNull Player helper, @NotNull UUID owner,
                             @NotNull String ownerName) {
        deps.collab().join(helper.getUniqueId(), helper.getName(), owner, helper.hasPermission(Permissions.JOIN_ANY))
                .thenAcceptAsync(result -> runIfOnline(helper, () -> {
                    helper.sendMessage(deps.replies().join(result, ownerName));
                    if (result instanceof JoinResult.Joined joined) {
                        deps.handling().joined(helper, joined.ticket());
                    }
                }), deps.mainThread())
                .exceptionally(thrown -> failed(deps, helper, thrown));
    }

    private static void leave(@NotNull Dependencies deps, @NotNull Player helper) {
        deps.collab().leave(helper.getUniqueId(), helper.getName())
                .thenCompose(left -> ownerNames(deps, left).thenApply(names -> (Runnable) () -> {
                    helper.sendMessage(deps.replies().left(left, names));
                    if (left.isPresent()) {
                        deps.effects().ended(helper.getUniqueId());
                    }
                }))
                .thenAcceptAsync(run -> runIfOnline(helper, run), deps.mainThread())
                .exceptionally(thrown -> failed(deps, helper, thrown));
    }

    /** /ticket mentor add and remove: two names, each of someone who has joined. */
    private static int mentor(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context,
                              boolean add) {
        CommandSender sender = sender(context);
        return named(deps, context, MENTOR, (mentor, mentorName) -> named(deps, context, MENTEE,
                (mentee, menteeName) -> {
                    if (add && mentor.equals(mentee)) {
                        sender.sendMessage(deps.replies().message(MessageKeys.MENTOR_SELF));
                        return;
                    }
                    reply(deps, sender, add
                            ? deps.mentors().add(mentor, mentee, senderId(context))
                                    .thenApply(added -> deps.replies().mentorAdded(added, mentorName, menteeName))
                            : deps.mentors().remove(mentor, mentee)
                                    .thenApply(removed -> deps.replies().mentorRemoved(removed, mentorName,
                                            menteeName)));
                }));
    }

    /** /ticket transcript: a dialog for a player, chat lines for the console. */
    private static int transcript(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context,
                                  int page) {
        long ticketId = LongArgumentType.getLong(context, TICKET);
        if (sender(context) instanceof Player player) {
            deps.historyDialogs().openTranscript(player, ticketId, page, Player::closeDialog);
            return Command.SINGLE_SUCCESS;
        }
        return lines(deps, sender(context), deps.transcripts().page(ticketId, page)
                .thenCompose(transcript -> deps.names()
                        .namesOf(transcript.lines().stream().map(TranscriptLine::sender).toList())
                        .thenApply(names -> deps.replies().transcript(transcript, names))));
    }

    /** /ticket duty off with one argument: the sender's own time off. */
    private static int dutyOff(@NotNull Dependencies deps, @NotNull CommandContext<CommandSourceStack> context) {
        if (!sender(context).hasPermission(Permissions.DUTY)) {
            // Someone who may only take others off duty left out the duration.
            sender(context).sendMessage(deps.replies().message(MessageKeys.DUTY_USAGE_OTHERS));
            return Command.SINGLE_SUCCESS;
        }
        return player(deps, context, player -> reply(deps, player, deps.duty()
                .goOff(player.getUniqueId(), StringArgumentType.getString(context, TIME), false)
                .thenApply(deps.replies()::duty)));
    }

    /** The name shown for whoever ran the command. */
    private static @NotNull String senderName(@NotNull CommandContext<CommandSourceStack> context) {
        return sender(context) instanceof Player player ? player.getName() : CONSOLE_NAME;
    }

    /** The sender as a player's UUID; empty for the console. */
    private static @NotNull Optional<UUID> senderId(@NotNull CommandContext<CommandSourceStack> context) {
        return sender(context) instanceof Player player ? Optional.of(player.getUniqueId()) : Optional.empty();
    }

    /** A shop command exists only while the shop is on, and then only for those with the permission. */
    private static @NotNull Predicate<CommandSourceStack> shop(@NotNull Dependencies deps, @NotNull String permission) {
        return source -> deps.shopEnabled().getAsBoolean() && source.getSender().hasPermission(permission);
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
                        case StatusResult.OnHold onHold -> onHold.ticket().lead().ifPresent(involved::add);
                        case StatusResult.Suspended ignored -> { }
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
                .exceptionally(thrown -> failed(deps, staff, thrown));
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
                .exceptionally(thrown -> failed(deps, staff, thrown));
    }

    private static void info(@NotNull Dependencies deps, @NotNull Player staff) {
        handled(deps, staff, ticket -> lines(deps, staff, deps.details().of(ticket).thenCompose(typeData -> {
            Set<UUID> involved = new HashSet<>();
            involved.add(ticket.owner());
            Optional.ofNullable(typeData.get(ReportType.REPORTED_FIELD)).map(UUID::fromString).ifPresent(involved::add);
            ticket.lead().ifPresent(involved::add);
            return deps.collab().helpersOf(ticket.id()).thenCompose(helpers -> {
                involved.addAll(helpers);
                return deps.names().namesOf(involved).thenApply(names -> {
                    List<Component> all = new ArrayList<>(deps.replies().info(ticket, names, typeData));
                    all.addAll(deps.replies().infoHandlers(ticket, helpers, names));
                    return all;
                });
            });
        })));
    }

    /** Runs an action on the ticket the staff member is leading or helping on, or tells them there is none. */
    private static void handled(@NotNull Dependencies deps, @NotNull Player staff,
                                @NotNull Consumer<Ticket> action) {
        deps.collab().handling(staff.getUniqueId())
                .thenAcceptAsync(current -> runIfOnline(staff, () -> {
                    if (current.isEmpty()) {
                        staff.sendMessage(deps.replies().message(MessageKeys.HANDLING_NOT_HANDLING));
                    } else {
                        action.accept(current.get());
                    }
                }), deps.mainThread())
                .exceptionally(thrown -> failed(deps, staff, thrown));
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
                            deps.effects().ended(staff.getUniqueId());
                        }
                    });
                })
                .thenAcceptAsync(run -> runIfOnline(staff, run), deps.mainThread())
                .exceptionally(thrown -> failed(deps, staff, thrown));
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
        }).thenAcceptAsync(Runnable::run, deps.mainThread()).exceptionally(thrown -> failed(deps, sender, thrown));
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
        }, deps.mainThread()).exceptionally(thrown -> failed(deps, sender, thrown));
        return Command.SINGLE_SUCCESS;
    }

    /**
     * A service has logged its own failure; anything else is logged here. The sender only learns
     * that something failed.
     */
    private static Void failed(@NotNull Dependencies deps, @NotNull CommandSender sender,
                               @NotNull Throwable thrown) {
        LoggedTasks.logUnlessLogged(deps.logger(), "finish a /ticket command", thrown);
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
