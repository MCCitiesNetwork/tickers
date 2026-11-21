package com.minecraftcitiesnetwork.tickers.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.TicketOutcome;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.shop.AdjustResult;
import com.minecraftcitiesnetwork.tickers.shop.LedgerLine;
import com.minecraftcitiesnetwork.tickers.shop.PurchaseResult;
import com.minecraftcitiesnetwork.tickers.stats.HistoryEntry;
import com.minecraftcitiesnetwork.tickers.stats.HistoryPage;
import com.minecraftcitiesnetwork.tickers.stats.StaffStats;
import com.minecraftcitiesnetwork.tickers.ticket.Times;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

/**
 * What staff read about stats, history and shop points. Every switch is exhaustive, so a new
 * result case fails to compile until it has a message.
 *
 * <p>Methods taking {@code names} expect the current names of every player involved, looked up
 * once by the caller.
 */
public final class StatsReplies {

    private final MessageContainer messages;
    private final AtomicReference<TicketSettings> settings;
    private final AtomicReference<HelpMenuSettings> menu;

    public StatsReplies(@NotNull MessageContainer messages, @NotNull AtomicReference<TicketSettings> settings,
                        @NotNull AtomicReference<HelpMenuSettings> menu) {
        this.messages = messages;
        this.settings = settings;
        this.menu = menu;
    }

    public @NotNull List<Component> staffStats(@NotNull StaffStats stats, @NotNull Map<UUID, Optional<String>> names) {
        return List.of(
                message(MessageKeys.STAFF_STATS_HEADER, MessageContainer.value("staff", Names.display(stats.staff(), names))),
                count(MessageKeys.STAFF_STATS_RESOLVED, stats.resolved()),
                count(MessageKeys.STAFF_STATS_REJECTED, stats.rejected()),
                count(MessageKeys.STAFF_STATS_TOTAL, stats.total()));
    }

    public @NotNull List<Component> top(@NotNull List<StaffStats> board, @NotNull Map<UUID, Optional<String>> names) {
        if (board.isEmpty()) {
            return List.of(message(MessageKeys.TOP_EMPTY));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.TOP_HEADER));
        int rank = 1;
        for (StaffStats stats : board) {
            lines.add(message(MessageKeys.TOP_ROW,
                    MessageContainer.value("rank", String.valueOf(rank++)),
                    MessageContainer.value("staff", Names.display(stats.staff(), names)),
                    MessageContainer.value("total", String.valueOf(stats.total())),
                    MessageContainer.value("resolved", String.valueOf(stats.resolved())),
                    MessageContainer.value("rejected", String.valueOf(stats.rejected()))));
        }
        return lines;
    }

    public @NotNull List<Component> history(@NotNull HistoryPage page, @NotNull Map<UUID, Optional<String>> names) {
        if (page.entries().isEmpty()) {
            return List.of(message(MessageKeys.HISTORY_EMPTY));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.HISTORY_HEADER, MessageContainer.value("page", String.valueOf(page.page())),
                MessageContainer.value("pages", String.valueOf(page.pages()))));
        for (HistoryEntry entry : page.entries()) {
            lines.add(message(MessageKeys.HISTORY_ROW,
                    MessageContainer.value("id", String.valueOf(entry.ticket().id())),
                    time(entry.finishedTime()),
                    MessageContainer.value("owner", Names.display(entry.ticket().owner(), names)),
                    MessageContainer.markup("category", this.menu.get().categoryLabel(entry.ticket().category())),
                    MessageContainer.markup("outcome", outcome(entry.outcome())),
                    MessageContainer.value("staff", entry.finishedBy().map(staff -> Names.display(staff, names))
                            .orElseGet(() -> this.messages.plaintextMessageFor(MessageKeys.HISTORY_BY_NOBODY)))));
        }
        return lines;
    }

    /** How one finished ticket ended: the outcome, who handled it, and the reason if it was rejected. */
    public @NotNull List<Component> ending(@NotNull HistoryEntry entry, @NotNull Map<UUID, Optional<String>> names) {
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.HISTORY_DETAIL_ENDED,
                MessageContainer.markup("outcome", outcome(entry.outcome())),
                MessageContainer.value("staff", entry.finishedBy().map(staff -> Names.display(staff, names))
                        .orElseGet(() -> this.messages.plaintextMessageFor(MessageKeys.HISTORY_BY_NOBODY))),
                time(entry.finishedTime())));
        if (!entry.handlers().isEmpty()) {
            lines.add(message(MessageKeys.HISTORY_DETAIL_HANDLERS, MessageContainer.value("staff",
                    entry.handlers().stream().map(staff -> Names.display(staff, names))
                            .collect(Collectors.joining(", ")))));
        }
        // value(): the reason is what a staff member typed or chose, so it is never parsed.
        entry.rejectReason().ifPresent(reason ->
                lines.add(message(MessageKeys.HISTORY_DETAIL_REASON, MessageContainer.value("reason", reason))));
        return lines;
    }

    /** How a ticket ended, in its own wording and colour. */
    public @NotNull Component outcome(@NotNull TicketOutcome outcome) {
        return message(switch (outcome) {
            case RESOLVED -> MessageKeys.OUTCOME_RESOLVED;
            case CANCELLED -> MessageKeys.OUTCOME_CANCELLED;
            case REJECTED -> MessageKeys.OUTCOME_REJECTED;
            case DROPPED -> MessageKeys.OUTCOME_DROPPED;
            case REMOVED -> MessageKeys.OUTCOME_REMOVED;
        });
    }

    public @NotNull Component resetDone(@NotNull String staffName) {
        return message(MessageKeys.RESET_DONE, MessageContainer.value("staff", staffName));
    }

    public @NotNull Component resetConfirmNeeded(@NotNull String staffName) {
        return message(MessageKeys.RESET_CONFIRM_NEEDED, MessageContainer.value("staff", staffName));
    }

    public @NotNull Component balance(long balance) {
        return message(MessageKeys.POINTS_BALANCE, MessageContainer.value("balance", String.valueOf(balance)));
    }

    public @NotNull Component balanceOf(@NotNull String staffName, long balance) {
        return message(MessageKeys.POINTS_BALANCE_OTHER, MessageContainer.value("staff", staffName),
                MessageContainer.value("balance", String.valueOf(balance)));
    }

    public @NotNull Component purchase(@NotNull PurchaseResult result) {
        return switch (result) {
            // A reward's name is the server owner's own template, so parsing it is right.
            case PurchaseResult.Bought bought -> message(MessageKeys.POINTS_BOUGHT,
                    MessageContainer.markup("name", MiniMessage.miniMessage().deserialize(bought.reward().name())),
                    MessageContainer.value("balance", String.valueOf(bought.balanceAfter())));
            case PurchaseResult.NotEnough notEnough -> message(MessageKeys.POINTS_NOT_ENOUGH,
                    MessageContainer.value("needed", String.valueOf(notEnough.needed())));
            case PurchaseResult.ShopClosed ignored -> message(MessageKeys.POINTS_SHOP_CLOSED);
            case PurchaseResult.NoSuchReward ignored -> message(MessageKeys.POINTS_NO_SUCH_REWARD);
        };
    }

    public @NotNull Component adjust(@NotNull AdjustResult result, @NotNull String staffName) {
        return switch (result) {
            case AdjustResult.Adjusted adjusted -> message(MessageKeys.POINTS_ADJUSTED,
                    MessageContainer.value("staff", staffName),
                    MessageContainer.value("balance", String.valueOf(adjusted.balanceAfter())));
            case AdjustResult.WouldGoNegative negative -> message(MessageKeys.POINTS_WOULD_GO_NEGATIVE,
                    MessageContainer.value("staff", staffName),
                    MessageContainer.value("balance", String.valueOf(negative.balance())));
        };
    }

    /** One staff member's points log, newest first. */
    public @NotNull List<Component> log(@NotNull List<LedgerLine> log, @NotNull String staffName,
                                        @NotNull Map<UUID, Optional<String>> names) {
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.POINTS_LOG_HEADER, MessageContainer.value("staff", staffName)));
        if (log.isEmpty()) {
            lines.add(message(MessageKeys.POINTS_LOG_EMPTY));
        }
        for (LedgerLine line : log) {
            lines.add(switch (line.kind()) {
                case EARN_RESOLVE -> message(MessageKeys.POINTS_LOG_EARN_RESOLVE, time(line.time()),
                        MessageContainer.value("delta", String.valueOf(line.delta())), ticket(line));
                case EARN_REJECT -> message(MessageKeys.POINTS_LOG_EARN_REJECT, time(line.time()),
                        MessageContainer.value("delta", String.valueOf(line.delta())), ticket(line));
                case PURCHASE -> message(MessageKeys.POINTS_LOG_PURCHASE, time(line.time()),
                        MessageContainer.value("delta", String.valueOf(line.delta())),
                        MessageContainer.value("reward", line.rewardId().orElse("")));
                case ADJUST -> message(MessageKeys.POINTS_LOG_ADJUST, time(line.time()),
                        MessageContainer.value("delta", (line.delta() >= 0 ? "+" : "") + line.delta()),
                        MessageContainer.value("actor", line.actor().map(actor -> Names.display(actor, names))
                                .orElseGet(() -> this.messages.plaintextMessageFor(MessageKeys.HISTORY_BY_NOBODY))),
                        // value(): the note is what an admin typed, so it is never parsed.
                        MessageContainer.value("note", line.note().orElse("")));
            });
        }
        return lines;
    }

    /** Every purchase, newest first. */
    public @NotNull List<Component> purchases(@NotNull List<LedgerLine> purchases,
                                              @NotNull Map<UUID, Optional<String>> names) {
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.POINTS_PURCHASES_HEADER));
        if (purchases.isEmpty()) {
            lines.add(message(MessageKeys.POINTS_LOG_EMPTY));
        }
        for (LedgerLine line : purchases) {
            lines.add(message(MessageKeys.POINTS_PURCHASE_ROW, time(line.time()),
                    MessageContainer.value("staff", Names.display(line.staff(), names)),
                    MessageContainer.value("reward", line.rewardId().orElse("")),
                    MessageContainer.value("cost", String.valueOf(-line.delta()))));
        }
        return lines;
    }

    public @NotNull Component message(@NotNull String key, @NotNull TagResolver... placeholders) {
        return this.messages.messageFor(key, placeholders);
    }

    private @NotNull TagResolver time(@NotNull Instant instant) {
        return MessageContainer.value("time", Times.format(instant, this.settings.get().zone()));
    }

    private static @NotNull TagResolver ticket(@NotNull LedgerLine line) {
        return MessageContainer.value("ticket", line.ticketId().map(String::valueOf).orElse("?"));
    }

    private @NotNull Component count(@NotNull String key, int count) {
        return message(key, MessageContainer.value("count", String.valueOf(count)));
    }
}
