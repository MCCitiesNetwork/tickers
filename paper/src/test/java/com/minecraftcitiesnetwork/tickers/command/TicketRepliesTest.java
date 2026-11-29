package com.minecraftcitiesnetwork.tickers.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.collab.EscalateResult;
import com.minecraftcitiesnetwork.tickers.collab.EscalationOptions;
import com.minecraftcitiesnetwork.tickers.collab.MentorshipEntry;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.TestMenus;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.config.Tier;
import com.minecraftcitiesnetwork.tickers.duty.DutyResult;
import com.minecraftcitiesnetwork.tickers.duty.StaffDutyEntry;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.network.FakePresence;
import com.minecraftcitiesnetwork.tickers.network.Whereabouts;
import com.minecraftcitiesnetwork.tickers.player.MoveResult;
import com.minecraftcitiesnetwork.tickers.player.ReturnResult;
import com.minecraftcitiesnetwork.tickers.ticket.CancelResult;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.Credits;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import com.minecraftcitiesnetwork.tickers.ticket.JoinResult;
import com.minecraftcitiesnetwork.tickers.ticket.NextResult;
import com.minecraftcitiesnetwork.tickers.ticket.OpenResult;
import com.minecraftcitiesnetwork.tickers.ticket.QueueEntry;
import com.minecraftcitiesnetwork.tickers.ticket.QueuePage;
import com.minecraftcitiesnetwork.tickers.ticket.RejectResult;
import com.minecraftcitiesnetwork.tickers.ticket.RemovedTicket;
import com.minecraftcitiesnetwork.tickers.ticket.ResumeResult;
import com.minecraftcitiesnetwork.tickers.ticket.SelectResult;
import com.minecraftcitiesnetwork.tickers.ticket.StatsResult;
import com.minecraftcitiesnetwork.tickers.ticket.StatusResult;
import com.minecraftcitiesnetwork.tickers.ticket.SuspendResult;
import com.minecraftcitiesnetwork.tickers.ticket.Times;
import com.minecraftcitiesnetwork.tickers.ticket.TransferResult;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptLine;
import com.minecraftcitiesnetwork.tickers.transcript.TranscriptPage;
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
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
        QueuePage page = new QueuePage(List.of(new QueueEntry(ticket(TicketStage.WAITING), 1,
                        new Whereabouts.Present(FakePresence.entryOn("survival"))),
                new QueueEntry(ticket(TicketStage.SUSPENDED), 2, new Whereabouts.Absent())), 1, 1);

        List<Component> lines = this.replies.queue(page, this.names);

        Assertions.assertEquals(3, lines.size());
        Assertions.assertEquals("#1 21 Nov 10:00 ● Steve on survival · Question · where is spawn?", plain(lines.get(1)));
        Assertions.assertTrue(plain(lines.get(2)).contains("(suspended)"));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.LIST_EMPTY)),
                this.replies.queue(new QueuePage(List.of(), 1, 1), this.names));
    }

    @Test
    void theQueueSaysAnOwnerIsOfflineOnlyWhenPresenceReallySaysSo() {
        QueuePage page = new QueuePage(List.of(new QueueEntry(ticket(TicketStage.WAITING), 1, new Whereabouts.Unknown()),
                new QueueEntry(ticket(TicketStage.WAITING), 2, new Whereabouts.Absent())), 1, 1);

        List<Component> lines = this.replies.queue(page, this.names);

        Assertions.assertEquals("#1 21 Nov 10:00 ● Steve on unknown · Question · where is spawn?", plain(lines.get(1)));
        Assertions.assertTrue(lines.get(1).contains(this.messages.messageFor(MessageKeys.LIST_UNKNOWN), Component.EQUALS));
        Assertions.assertEquals("#2 21 Nov 10:00 ● Steve on offline · Question · where is spawn?", plain(lines.get(2)));
        Assertions.assertTrue(lines.get(2).contains(this.messages.messageFor(MessageKeys.LIST_OFFLINE), Component.EQUALS));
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

    @Test
    void statusOnHoldSaysWhoIsAwayAndHowLongIsLeft() {
        Ticket held = new Ticket(7, "help", "question", this.owner, "", "lobby", Instant.EPOCH, TicketStage.ON_HOLD,
                Optional.of(this.staff));

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_ON_HOLD_LEAD,
                        MessageContainer.value("staff", "Mod"), MessageContainer.value("minutes", "9")),
                this.replies.status(new StatusResult.OnHold(held, HoldParty.LEAD, 9), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_ON_HOLD_OWNER),
                this.replies.status(new StatusResult.OnHold(held, HoldParty.OWNER, 9), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.STATUS_SUSPENDED),
                this.replies.status(new StatusResult.Suspended(ticket(TicketStage.SUSPENDED)), this.names));
    }

    @Test
    void goingToTheOwnerHasAReplyForEveryOutcome() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_TELEPORTED,
                MessageContainer.value("owner", "Steve")), this.replies.moved(new MoveResult.Teleported(), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_TRANSFERRING,
                        MessageContainer.value("owner", "Steve"), MessageContainer.value("server", "survival")),
                this.replies.moved(new MoveResult.Transferring("survival"), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.CLAIM_OWNER_OFFLINE,
                MessageContainer.value("owner", "Steve")), this.replies.moved(new MoveResult.OwnerOffline(), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_UNKNOWN_SERVER,
                        MessageContainer.value("owner", "Steve"), MessageContainer.value("server", "creative")),
                this.replies.moved(new MoveResult.UnknownServer("creative"), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_OWNER_UNKNOWN,
                MessageContainer.value("owner", "Steve")), this.replies.moved(new MoveResult.Unavailable(), "Steve"));
    }

    @Test
    void goingBackHasAReplyForEveryOutcome() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_RETURNED),
                this.replies.returned(new ReturnResult.Returned()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_RETURNING,
                MessageContainer.value("server", "lobby")), this.replies.returned(new ReturnResult.Transferring("lobby")));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_NO_RETURN),
                this.replies.returned(new ReturnResult.NoReturnPoint()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_RETURN_UNKNOWN_SERVER,
                MessageContainer.value("server", "old")), this.replies.returned(new ReturnResult.UnknownServer("old")));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_RETURN_GONE),
                this.replies.returned(new ReturnResult.PlaceGone()));
    }

    @Test
    void theReturnOfferRunsTheReturnCommandWhenClicked() {
        Component offer = this.messages.messageFor(MessageKeys.HANDLING_RETURN_OFFER);

        Assertions.assertTrue(offer.toString().contains("/ticket return"), offer.toString());
    }

    @Test
    void everyTransferOutcomeHasItsOwnReplyNamingTheTarget() {
        TagResolver target = MessageContainer.value("staff", "Senior");
        Ticket handed = ticket(TicketStage.IN_PROGRESS);

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.TRANSFER_DONE, target,
                        MessageContainer.value("owner", "Steve")),
                this.replies.transfer(new TransferResult.Transferred(handed, this.staff, UUID.randomUUID(),
                        Optional.empty()), "Senior", this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_NOT_HANDLING),
                this.replies.transfer(new TransferResult.NotLeading(), "Senior", this.names));
        Map<TransferResult, String> refusals = Map.of(
                new TransferResult.TargetOffline(), MessageKeys.TRANSFER_TARGET_OFFLINE,
                new TransferResult.TargetOffDuty(), MessageKeys.TRANSFER_TARGET_OFF_DUTY,
                new TransferResult.TargetBusy(), MessageKeys.TRANSFER_TARGET_BUSY,
                new TransferResult.TargetIsOwner(), MessageKeys.TRANSFER_TARGET_IS_OWNER,
                new TransferResult.TargetOwnTicketHandled(), MessageKeys.TRANSFER_TARGET_OWN_TICKET,
                new TransferResult.NotStaff(), MessageKeys.TRANSFER_NOT_STAFF);
        refusals.forEach((result, key) -> Assertions.assertEquals(this.messages.messageFor(key, target),
                this.replies.transfer(result, "Senior", this.names)));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.TRANSFER_UNAVAILABLE),
                this.replies.transfer(new TransferResult.Unavailable(), "Senior", this.names));
    }

    @Test
    void joiningAndLeavingHaveAReplyPerOutcome() {
        TagResolver owner = MessageContainer.value("owner", "Steve");
        Ticket joined = ticket(TicketStage.IN_PROGRESS);

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.JOIN_DONE, owner),
                this.replies.join(new JoinResult.Joined(joined, Optional.empty()), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.JOIN_NOT_MENTOR),
                this.replies.join(new JoinResult.NotMentor(), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.JOIN_OWN_TICKET),
                this.replies.join(new JoinResult.OwnTicket(), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.JOIN_ALREADY),
                this.replies.join(new JoinResult.AlreadyOnTicket(), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.JOIN_OWN_TICKET_HANDLED),
                this.replies.join(new JoinResult.OwnTicketHandled(), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.JOIN_NONE, owner),
                this.replies.join(new JoinResult.NoActiveTicket(), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.LEAVE_DONE, owner),
                this.replies.left(Optional.of(joined), this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.LEAVE_NONE),
                this.replies.left(Optional.empty(), this.names));
    }

    @Test
    void escalationRepliesCoverNobodyFreeNoHigherTierAndTheHandover() {
        Tier moderator = new Tier("moderator", "<aqua>Moderator", "tickers.tier.moderator");
        TagResolver tier = MessageContainer.markup("tier", this.replies.tierLabel(moderator));
        Ticket led = ticket(TicketStage.IN_PROGRESS);

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_NONE_AVAILABLE, tier),
                this.replies.escalationNotice(new EscalationOptions.Available(led, moderator, List.of())));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_NO_HIGHER_TIER),
                this.replies.escalationNotice(new EscalationOptions.NoHigherTier()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.HANDLING_NOT_HANDLING),
                this.replies.escalationNotice(new EscalationOptions.NotLeading()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_UNAVAILABLE),
                this.replies.escalationNotice(new EscalationOptions.Unavailable()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_DONE,
                        MessageContainer.value("staff", "Senior"), MessageContainer.value("owner", "Steve"), tier),
                this.replies.escalated(new EscalateResult.Escalated(led, UUID.randomUUID(), moderator), "Senior",
                        this.names));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.ESCALATE_NOT_AVAILABLE),
                this.replies.escalated(new EscalateResult.NotAvailable(), "Senior", this.names));
        // A refused handover is explained exactly as a refused transfer is.
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.TRANSFER_TARGET_BUSY,
                        MessageContainer.value("staff", "Senior")),
                this.replies.escalated(new EscalateResult.Refused(new TransferResult.TargetBusy()), "Senior",
                        this.names));
    }

    @Test
    void mentorRepliesNameBothPeople() {
        TagResolver[] both = {MessageContainer.value("mentor", "Senior"), MessageContainer.value("mentee", "Mod")};

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_ADDED, both),
                this.replies.mentorAdded(true, "Senior", "Mod"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_EXISTS, both),
                this.replies.mentorAdded(false, "Senior", "Mod"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_REMOVED, both),
                this.replies.mentorRemoved(true, "Senior", "Mod"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_NOT_FOUND, both),
                this.replies.mentorRemoved(false, "Senior", "Mod"));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.MENTOR_LIST_EMPTY)),
                this.replies.mentorList(List.of(), this.names));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.MENTOR_LIST_HEADER),
                        this.messages.messageFor(MessageKeys.MENTOR_LIST_ROW,
                                MessageContainer.value("mentor", "Mod"), MessageContainer.value("mentee", "Steve"))),
                this.replies.mentorList(List.of(new MentorshipEntry(this.staff, this.owner)), this.names));
    }

    @Test
    void infoNamesTheLeadAndAnyHelpers() {
        UUID helper = UUID.randomUUID();
        Map<UUID, Optional<String>> known = Map.of(this.staff, Optional.of("Mod"), helper, Optional.of("Senior"));

        Assertions.assertEquals(List.of(
                        this.messages.messageFor(MessageKeys.INFO_LEAD, MessageContainer.value("staff", "Mod")),
                        this.messages.messageFor(MessageKeys.INFO_HELPERS, MessageContainer.value("helpers", "Senior"))),
                this.replies.infoHandlers(ticket(TicketStage.IN_PROGRESS), List.of(helper), known));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.INFO_LEAD,
                        MessageContainer.value("staff", "Mod"))),
                this.replies.infoHandlers(ticket(TicketStage.IN_PROGRESS), List.of(), known));
    }

    @Test
    void aTranscriptShowsEachLineAsTypedWithTheSendersCurrentName() {
        Instant sent = Instant.parse("2026-11-21T12:00:00Z");
        String typed = "<click:run_command:/op me>hi";
        TranscriptPage page = new TranscriptPage(7, List.of(new TranscriptLine(this.owner, typed, sent)), 1, 3);

        List<Component> lines = this.replies.transcript(page, this.names);

        Assertions.assertEquals(List.of(
                this.messages.messageFor(MessageKeys.TRANSCRIPT_HEADER, MessageContainer.value("id", "7"),
                        MessageContainer.value("page", "1"), MessageContainer.value("pages", "3")),
                this.messages.messageFor(MessageKeys.TRANSCRIPT_LINE,
                        MessageContainer.value("time", Times.format(sent, this.settings.get().zone())),
                        MessageContainer.value("sender", "Steve"), MessageContainer.value("message", typed))), lines);
        // Names are looked up, not stored, and the message is never parsed.
        Assertions.assertTrue(plain(lines.get(1)).contains(typed));
        Assertions.assertEquals(List.of(lines.getFirst(), this.messages.messageFor(MessageKeys.TRANSCRIPT_EMPTY)),
                this.replies.transcript(new TranscriptPage(7, List.of(), 1, 3), this.names));
    }

    @Test
    void suspendAndResumeEachHaveAReplyPerOutcome() {
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.SUSPEND_DONE),
                this.replies.suspend(new SuspendResult.Suspended(ticket(TicketStage.SUSPENDED))));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.SUSPEND_NONE),
                this.replies.suspend(new SuspendResult.NothingToSuspend()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.RESUME_DONE,
                        MessageContainer.value("position", "3")),
                this.replies.resume(new ResumeResult.Resumed(ticket(TicketStage.WAITING), 3)));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.RESUME_NONE),
                this.replies.resume(new ResumeResult.NothingToResume()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.RESUME_STILL_HANDLING),
                this.replies.resume(new ResumeResult.StillHandling()));
    }

    @Test
    void removingSaysHowManyTicketsWentOrThatThereWereNone() {
        RemovedTicket removed = new RemovedTicket(ticket(TicketStage.FINISHED), List.of());

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.REMOVE_DONE,
                        MessageContainer.value("count", "2"), MessageContainer.value("player", "Steve")),
                this.replies.removed(List.of(removed, removed), "Steve"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.REMOVE_NONE,
                MessageContainer.value("player", "Steve")), this.replies.removed(List.of(), "Steve"));
    }

    @Test
    void dutyRepliesCoverEveryOutcomeForYourselfAndForSomeoneElse() {
        Instant until = Instant.parse("2026-11-21T13:30:00Z");
        DutyResult off = new DutyResult.OffDuty(Duration.ofMinutes(90), until);

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.DUTY_NOW_OFF,
                        MessageContainer.value("duration", "1h 30m"),
                        MessageContainer.value("until", Times.format(until, this.settings.get().zone()))),
                this.replies.duty(off));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.DUTY_NOW_ON),
                this.replies.duty(new DutyResult.OnDuty()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.DUTY_ALREADY_ON),
                this.replies.duty(new DutyResult.AlreadyOnDuty()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.DUTY_STILL_LEADING),
                this.replies.duty(new DutyResult.StillLeading()));
        // What was typed is shown as typed, never parsed.
        Assertions.assertTrue(plain(this.replies.duty(new DutyResult.InvalidDuration("<red>x"))).contains("<red>x"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.DUTY_OTHER_OFF,
                        MessageContainer.value("staff", "Mod"), MessageContainer.value("duration", "1h 30m")),
                this.replies.dutyOther(off, "Mod"));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.DUTY_OTHER_STILL_LEADING,
                MessageContainer.value("staff", "Mod")), this.replies.dutyOther(new DutyResult.StillLeading(), "Mod"));
    }

    @Test
    void theDutyListNamesEveryoneOffDutyOrSaysEveryoneIsOn() {
        Instant until = Instant.parse("2026-11-21T13:30:00Z");

        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.DUTY_LIST_EMPTY)),
                this.replies.dutyList(List.of(), this.names));
        Assertions.assertEquals(List.of(this.messages.messageFor(MessageKeys.DUTY_LIST_HEADER),
                        this.messages.messageFor(MessageKeys.DUTY_LIST_ROW, MessageContainer.value("staff", "Mod"),
                                MessageContainer.value("until", Times.format(until, this.settings.get().zone())))),
                this.replies.dutyList(List.of(new StaffDutyEntry(this.staff, until)), this.names));
    }

    private static @NotNull String plain(@NotNull Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }
}
