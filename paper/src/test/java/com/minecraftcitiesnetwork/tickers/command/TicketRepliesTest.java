package com.minecraftcitiesnetwork.tickers.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.TestMenus;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.ticket.CancelResult;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.Credits;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.NextResult;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.QueueEntry;
import com.minecraftcitiesnetwork.tickers.ticket.QueuePage;
import com.minecraftcitiesnetwork.tickers.ticket.RejectResult;
import com.minecraftcitiesnetwork.tickers.ticket.SelectResult;
import com.minecraftcitiesnetwork.tickers.ticket.StatsResult;
import com.minecraftcitiesnetwork.tickers.ticket.StatusResult;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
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

class TicketRepliesTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final AtomicReference<TicketSettings> settings = new AtomicReference<>(TestSettings.defaults());
    private final AtomicReference<HelpMenuSettings> menu = new AtomicReference<>(TestMenus.shipped());
    private final TicketReplies replies = new TicketReplies(this.messages, this.settings, this.menu);
    private final UUID owner = UUID.randomUUID();
    private final UUID staff = UUID.randomUUID();
    private final Map<UUID, Optional<String>> names = Map.of(this.owner, Optional.of("Steve"), this.staff, Optional.of("Mod"));

    private @NotNull Ticket ticket(@NotNull TicketStage stage) {
        return new Ticket(7, "help", "question", this.owner, "where is spawn?", "lobby",
                Instant.parse("2026-11-21T10:00:00Z"), stage,
                stage == TicketStage.IN_PROGRESS ? Optional.of(this.staff) : Optional.empty());
    }

    private @NotNull Component stage(@NotNull String key) {
        return this.messages.messageFor(key);
    }

    @Test
    void anOpenedTicketConfirmsThePlaceAndTheDescriptionAsTyped() {
        Ticket opened = new Ticket(7, "help", "question", this.owner, "<red>hi", "lobby", Instant.EPOCH,
                TicketStage.WAITING, Optional.empty());

        Component reply = this.replies.open(new OpenResult.Opened(opened, 4));

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.OPEN_CONFIRMED,
                MessageContainer.value("position", "4"), MessageContainer.value("description", "<red>hi")), reply);
        Assertions.assertTrue(plain(reply).contains("<red>hi"));
    }

    @Test
    void anAlreadyOpenHelpTicketNamesItsStageAndAReportUsesItsOwnWording() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HELP_ALREADY_OPEN,
                        MessageContainer.markup("stage", stage(MessageKeys.STAGE_IN_PROGRESS))),
                this.replies.open(new OpenResult.AlreadyOpen(MessageKeys.HELP_ALREADY_OPEN,
                        Optional.of(ticket(TicketStage.IN_PROGRESS)))));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.REPORT_ALREADY_OPEN),
                this.replies.open(new OpenResult.AlreadyOpen(MessageKeys.REPORT_ALREADY_OPEN, Optional.empty())));
    }

    @Test
    void aCooldownSaysTheSecondsLeftAndNoStaffSaysSo() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.OPEN_COOLDOWN, MessageContainer.value("seconds", "37")),
                this.replies.open(new OpenResult.OnCooldown(37)));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.OPEN_NO_STAFF),
                this.replies.open(new OpenResult.NoStaff()));
    }

    @Test
    void anInvalidDescriptionNamesTheLimitThatApplies() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.OPEN_DESCRIPTION_TOO_LONG,
                MessageContainer.value("max", "1000")), this.replies.invalid(MessageKeys.OPEN_DESCRIPTION_TOO_LONG));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.OPEN_TOO_MANY_LINES,
                MessageContainer.value("max", "8")), this.replies.invalid(MessageKeys.OPEN_TOO_MANY_LINES));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.REPORT_SELF),
                this.replies.invalid(MessageKeys.REPORT_SELF));
    }

    @Test
    void everyClaimOutcomeHasItsOwnMessage() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_CLAIMED, MessageContainer.value("owner", "Steve")),
                this.replies.claim(new ClaimResult.Claimed(ticket(TicketStage.IN_PROGRESS), Optional.empty()), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_ALREADY_CLAIMED),
                this.replies.claim(new ClaimResult.AlreadyClaimed(), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_OWN_TICKET),
                this.replies.claim(new ClaimResult.OwnTicket(), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_ALREADY_LEADING),
                this.replies.claim(new ClaimResult.AlreadyLeading(), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_OWN_TICKET_HANDLED),
                this.replies.claim(new ClaimResult.OwnTicketHandled(), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.COMMON_TICKET_CHANGED,
                        MessageContainer.markup("stage", stage(MessageKeys.STAGE_FINISHED))),
                this.replies.claim(new ClaimResult.NotWaiting(TicketStage.FINISHED), this.names));
    }

    @Test
    void everyNextOutcomeHasItsOwnMessage() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_CLAIMED, MessageContainer.value("owner", "Steve")),
                this.replies.next(new NextResult.Claimed(ticket(TicketStage.IN_PROGRESS)), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_NONE_WAITING),
                this.replies.next(new NextResult.NoneWaiting(), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_NONE_ONLINE),
                this.replies.next(new NextResult.NoneOnline(), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_ALREADY_LEADING),
                this.replies.next(new NextResult.Refused(new ClaimResult.AlreadyLeading()), this.names));
    }

    @Test
    void everySelectOutcomeHasItsOwnMessage() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_CLAIMED, MessageContainer.value("owner", "Steve")),
                this.replies.select(new SelectResult.Claimed(ticket(TicketStage.IN_PROGRESS)), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.COMMON_UNKNOWN_PLAYER, MessageContainer.value("name", "Nobdy")),
                this.replies.select(new SelectResult.UnknownPlayer("Nobdy"), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_NOT_WAITING, MessageContainer.value("owner", "Steve")),
                this.replies.select(new SelectResult.NotWaiting(this.owner), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_OWN_TICKET),
                this.replies.select(new SelectResult.Refused(this.owner, new ClaimResult.OwnTicket()), this.names));
    }

    @Test
    void everyCancelOutcomeHasItsOwnMessage() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CANCEL_DONE),
                this.replies.cancel(new CancelResult.Cancelled(ticket(TicketStage.FINISHED))));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CANCEL_NONE),
                this.replies.cancel(new CancelResult.NoTicket()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CANCEL_NOT_WAITING,
                        MessageContainer.markup("stage", stage(MessageKeys.STAGE_IN_PROGRESS))),
                this.replies.cancel(new CancelResult.NotCancellable(TicketStage.IN_PROGRESS)));
    }

    @Test
    void rejectDropAndCloseEachHaveTheirOwnMessages() {
        Ticket finished = ticket(TicketStage.FINISHED);
        Component changed = this.messages.messageFor(MessageKeys.COMMON_TICKET_CHANGED,
                MessageContainer.markup("stage", stage(MessageKeys.STAGE_FINISHED)));

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.REJECT_REJECTED, MessageContainer.value("owner", "Steve")),
                this.replies.reject(new RejectResult.Rejected(finished, Credits.none()), this.names));
        Assertions.assertEquals(changed, this.replies.reject(new RejectResult.NotWaiting(TicketStage.FINISHED), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_DROPPED, MessageContainer.value("owner", "Steve")),
                this.replies.drop(new FinishResult.Finished(finished, Credits.none()), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_CLOSED, MessageContainer.value("owner", "Steve")),
                this.replies.close(new FinishResult.Finished(finished, Credits.none()), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_NOT_HANDLING),
                this.replies.drop(new FinishResult.NotLeading(), this.names));
        Assertions.assertEquals(changed, this.replies.close(new FinishResult.NotInExpectedStage(TicketStage.FINISHED), this.names));
    }

    @Test
    void everyStatusHasItsOwnMessage() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_NONE),
                this.replies.status(new StatusResult.NoTicket(), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_WAITING, MessageContainer.value("position", "2")),
                this.replies.status(new StatusResult.Waiting(ticket(TicketStage.WAITING), 2), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_IN_PROGRESS, MessageContainer.value("staff", "Mod")),
                this.replies.status(new StatusResult.InProgress(ticket(TicketStage.IN_PROGRESS), this.staff), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_OTHER,
                        MessageContainer.markup("stage", stage(MessageKeys.STAGE_ON_HOLD))),
                this.replies.status(new StatusResult.Other(ticket(TicketStage.ON_HOLD)), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_STAFF_LEADING, MessageContainer.value("owner", "Steve")),
                this.replies.status(new StatusResult.StaffLeading(ticket(TicketStage.IN_PROGRESS)), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_STAFF_IDLE),
                this.replies.status(new StatusResult.StaffIdle(), this.names));
    }

    @Test
    void statsListEveryCountAndNothingAboutRatings() {
        List<Component> lines = this.replies.stats(new StatsResult(3, 2, 5, 40));

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.STATS_HEADER),
                this.messages.messageFor(MessageKeys.STATS_WAITING, MessageContainer.value("count", "3")),
                this.messages.messageFor(MessageKeys.STATS_IN_PROGRESS, MessageContainer.value("count", "2")),
                this.messages.messageFor(MessageKeys.STATS_TODAY, MessageContainer.value("count", "5")),
                this.messages.messageFor(MessageKeys.STATS_ALL_TIME, MessageContainer.value("count", "40"))), lines);
    }

    @Test
    void theQueueListsAHeaderThenOneRowPerTicketOrSaysItIsEmpty() {
        QueuePage page = new QueuePage(List.of(new QueueEntry(ticket(TicketStage.WAITING), 1, true, Optional.of("survival")),
                new QueueEntry(ticket(TicketStage.SUSPENDED), 2, false, Optional.empty())), 1, 1);

        List<Component> lines = this.replies.queue(page, this.names);

        Assertions.assertEquals(3, lines.size());
        Assertions.assertEquals("#1 21 Nov 10:00 ● Steve on survival · Question · where is spawn?", plain(lines.get(1)));
        Assertions.assertTrue(plain(lines.get(2)).contains("(suspended)"));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.LIST_EMPTY)),
                this.replies.queue(new QueuePage(List.of(), 1, 1), this.names));
    }

    @Test
    void ticketInfoShowsEveryDetailAndWhoWasReported() {
        UUID reported = UUID.randomUUID();
        Map<UUID, Optional<String>> withReported = Map.of(this.owner, Optional.of("Steve"), reported, Optional.of("Griefer"));

        List<Component> lines = this.replies.info(ticket(TicketStage.IN_PROGRESS), withReported,
                Map.of(ReportType.REPORTED_FIELD, reported.toString()));

        List<String> text = lines.stream().map(TicketRepliesTest::plain).toList();
        Assertions.assertTrue(text.get(0).contains("Ticket #7"), text.toString());
        Assertions.assertTrue(text.contains("Owner: Steve"), text.toString());
        Assertions.assertTrue(text.contains("Type: help · Question"), text.toString());
        Assertions.assertTrue(text.contains("Opened: 21 Nov 10:00 on lobby"), text.toString());
        Assertions.assertTrue(text.contains("Details: where is spawn?"), text.toString());
        Assertions.assertTrue(text.contains("Reported: Griefer"), text.toString());
    }

    @Test
    void helpShowsStaffCommandsOnlyToStaff() {
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.HELP_TEXT_PLAYER)), this.replies.help(false));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.HELP_TEXT_PLAYER),
                this.messages.messageFor(MessageKeys.HELP_TEXT_STAFF)), this.replies.help(true));
    }

    private static @NotNull String plain(@NotNull Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
