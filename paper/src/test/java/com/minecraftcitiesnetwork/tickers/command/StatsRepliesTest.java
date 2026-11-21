package com.minecraftcitiesnetwork.tickers.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketOutcome;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.ShopReward;
import com.minecraftcitiesnetwork.tickers.config.TestMenus;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.shop.AdjustResult;
import com.minecraftcitiesnetwork.tickers.shop.LedgerLine;
import com.minecraftcitiesnetwork.tickers.shop.PurchaseResult;
import com.minecraftcitiesnetwork.tickers.stats.HistoryEntry;
import com.minecraftcitiesnetwork.tickers.stats.HistoryPage;
import com.minecraftcitiesnetwork.tickers.stats.StaffStats;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class StatsRepliesTest {

    private static final Instant TIME = Instant.parse("2026-11-21T10:00:00Z");

    private final MessageContainer messages = TestMessages.shipped();
    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final AtomicReference<HelpMenuSettings> menu = new AtomicReference<>(TestMenus.shipped());
    private final StatsReplies replies = new StatsReplies(this.messages, this.settings, this.menu);
    private final UUID owner = UUID.randomUUID();
    private final UUID staff = UUID.randomUUID();
    private final UUID admin = UUID.randomUUID();
    private final Map<UUID, Optional<String>> names = Map.of(this.owner, Optional.of("Steve"),
            this.staff, Optional.of("Mod"), this.admin, Optional.of("Boss"));

    @Test
    void staffStatsShowResolvedRejectedAndTheTotal() {
        Assertions.assertEquals(List.of(
                        this.messages.messageFor(MessageKeys.STAFF_STATS_HEADER, MessageContainer.value("staff", "Mod")),
                        this.messages.messageFor(MessageKeys.STAFF_STATS_RESOLVED, MessageContainer.value("count", "5")),
                        this.messages.messageFor(MessageKeys.STAFF_STATS_REJECTED, MessageContainer.value("count", "2")),
                        this.messages.messageFor(MessageKeys.STAFF_STATS_TOTAL, MessageContainer.value("count", "7"))),
                this.replies.staffStats(new StaffStats(this.staff, 5, 2), this.names));
    }

    @Test
    void theLeaderboardNumbersItsRowsAndSaysWhenItIsEmpty() {
        List<Component> lines = this.replies.top(List.of(new StaffStats(this.staff, 5, 2),
                new StaffStats(this.admin, 1, 0)), this.names);

        Assertions.assertEquals(3, lines.size());
        Assertions.assertEquals("#1 Mod · 7 finished (5 resolved, 2 rejected)", plain(lines.get(1)));
        Assertions.assertEquals("#2 Boss · 1 finished (1 resolved, 0 rejected)", plain(lines.get(2)));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.TOP_EMPTY)), this.replies.top(List.of(), this.names));
    }

    @Test
    void historyShowsWhoFinishedEachTicketAndHowItEnded() {
        Ticket ticket = new Ticket(9, "help", "question", this.owner, "", "lobby", TIME, TicketStage.FINISHED, Optional.empty());
        HistoryPage page = new HistoryPage(List.of(
                new HistoryEntry(ticket, TicketOutcome.RESOLVED, TIME, Optional.of(this.staff), List.of(this.staff), Optional.empty()),
                new HistoryEntry(ticket, TicketOutcome.REMOVED, TIME, Optional.empty(), List.of(), Optional.empty())), 1, 4);

        List<Component> lines = this.replies.history(page, this.names);

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HISTORY_HEADER, MessageContainer.value("page", "1"),
                MessageContainer.value("pages", "4")), lines.get(0));
        Assertions.assertEquals("#9 21 Nov 10:00 Steve · Question · resolved by Mod", plain(lines.get(1)));
        Assertions.assertEquals("#9 21 Nov 10:00 Steve · Question · removed by the console", plain(lines.get(2)));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.HISTORY_EMPTY)),
                this.replies.history(new HistoryPage(List.of(), 1, 1), this.names));
    }

    @Test
    void aFinishedTicketsEndingNamesItsHandlersAndShowsTheReasonAsTyped() {
        Ticket ticket = new Ticket(9, "help", "question", this.owner, "", "lobby", TIME, TicketStage.FINISHED, Optional.empty());
        HistoryEntry rejected = new HistoryEntry(ticket, TicketOutcome.REJECTED, TIME, Optional.of(this.staff), List.of(),
                Optional.of("<red>spam"));
        HistoryEntry resolved = new HistoryEntry(ticket, TicketOutcome.RESOLVED, TIME, Optional.of(this.staff),
                List.of(this.staff, this.admin), Optional.empty());

        Assertions.assertEquals(List.of("Ended: rejected by Mod on 21 Nov 10:00", "Reason: <red>spam"),
                this.replies.ending(rejected, this.names).stream().map(StatsRepliesTest::plain).toList());
        Assertions.assertEquals(List.of("Ended: resolved by Mod on 21 Nov 10:00", "Handled by: Mod, Boss"),
                this.replies.ending(resolved, this.names).stream().map(StatsRepliesTest::plain).toList());
    }

    @Test
    void everyOutcomeHasItsOwnWording() {
        for (TicketOutcome outcome : TicketOutcome.values()) {
            Assertions.assertFalse(plain(this.replies.outcome(outcome)).isBlank(), outcome.name());
        }
        Assertions.assertEquals("rejected", plain(this.replies.outcome(TicketOutcome.REJECTED)));
    }

    @Test
    void everyPurchaseOutcomeHasItsOwnMessage() {
        ShopReward cookie = TestShops.shipped().reward("cookie").orElseThrow();

        Assertions.assertEquals("SUPPORT » You bought A bag of cookies. (2 points left)",
                plain(this.replies.purchase(new PurchaseResult.Bought(cookie, 2))));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.POINTS_NOT_ENOUGH, MessageContainer.value("needed", "4")),
                this.replies.purchase(new PurchaseResult.NotEnough(4)));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.POINTS_SHOP_CLOSED),
                this.replies.purchase(new PurchaseResult.ShopClosed()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.POINTS_NO_SUCH_REWARD),
                this.replies.purchase(new PurchaseResult.NoSuchReward("gone")));
    }

    @Test
    void balancesAndAdjustmentsNameTheStaffMember() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.POINTS_BALANCE, MessageContainer.value("balance", "7")),
                this.replies.balance(7));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.POINTS_BALANCE_OTHER, MessageContainer.value("staff", "Mod"),
                MessageContainer.value("balance", "7")), this.replies.balanceOf("Mod", 7));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.POINTS_ADJUSTED, MessageContainer.value("staff", "Mod"),
                MessageContainer.value("balance", "9")), this.replies.adjust(new AdjustResult.Adjusted(9), "Mod"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.POINTS_WOULD_GO_NEGATIVE,
                        MessageContainer.value("staff", "Mod"), MessageContainer.value("balance", "1")),
                this.replies.adjust(new AdjustResult.WouldGoNegative(1), "Mod"));
    }

    @Test
    void theLogHasOneLinePerKindAndANoteIsShownAsTyped() {
        List<LedgerLine> log = List.of(
                new LedgerLine(this.staff, 1, LedgerLine.Kind.EARN_RESOLVE, Optional.of(12L), Optional.empty(), Optional.empty(), Optional.empty(), TIME),
                new LedgerLine(this.staff, 1, LedgerLine.Kind.EARN_REJECT, Optional.of(13L), Optional.empty(), Optional.empty(), Optional.empty(), TIME),
                new LedgerLine(this.staff, -3, LedgerLine.Kind.PURCHASE, Optional.empty(), Optional.of("cookie"), Optional.empty(), Optional.empty(), TIME),
                new LedgerLine(this.staff, 5, LedgerLine.Kind.ADJUST, Optional.empty(), Optional.empty(), Optional.of(this.admin), Optional.of("<red>bonus"), TIME),
                new LedgerLine(this.staff, -2, LedgerLine.Kind.ADJUST, Optional.empty(), Optional.empty(), Optional.empty(), Optional.of("fix"), TIME));

        List<String> lines = this.replies.log(log, "Mod", this.names).stream().map(StatsRepliesTest::plain).toList();

        Assertions.assertEquals(List.of("SUPPORT » Points log for Mod",
                "21 Nov 10:00 +1 resolved ticket #12",
                "21 Nov 10:00 +1 rejected ticket #13",
                "21 Nov 10:00 -3 bought cookie",
                "21 Nov 10:00 +5 by Boss: <red>bonus",
                "21 Nov 10:00 -2 by the console: fix"), lines);
        Assertions.assertEquals(2, this.replies.log(List.of(), "Mod", this.names).size());
    }

    @Test
    void thePurchaseLogNamesTheBuyerTheRewardAndItsCost() {
        List<LedgerLine> purchases = List.of(new LedgerLine(this.staff, -3, LedgerLine.Kind.PURCHASE, Optional.empty(),
                Optional.of("cookie"), Optional.empty(), Optional.empty(), TIME));

        List<String> lines = this.replies.purchases(purchases, this.names).stream().map(StatsRepliesTest::plain).toList();

        Assertions.assertEquals(List.of("SUPPORT » Purchases", "21 Nov 10:00 Mod bought cookie for 3 points"), lines);
    }

    @Test
    void resetRepliesNameTheStaffMember() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.RESET_DONE, MessageContainer.value("staff", "Mod")),
                this.replies.resetDone("Mod"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.RESET_CONFIRM_NEEDED, MessageContainer.value("staff", "Mod")),
                this.replies.resetConfirmNeeded("Mod"));
    }

    private static @NotNull String plain(@NotNull Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
