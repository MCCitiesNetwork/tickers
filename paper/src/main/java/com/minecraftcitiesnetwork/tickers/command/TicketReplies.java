package com.minecraftcitiesnetwork.tickers.command;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.duty.DutyResult;
import com.minecraftcitiesnetwork.tickers.duty.StaffDutyEntry;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.name.Names;
import com.minecraftcitiesnetwork.tickers.player.MoveResult;
import com.minecraftcitiesnetwork.tickers.player.ReturnResult;
import com.minecraftcitiesnetwork.tickers.ticket.CancelResult;
import com.minecraftcitiesnetwork.tickers.ticket.ClaimResult;
import com.minecraftcitiesnetwork.tickers.ticket.FinishResult;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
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
import com.minecraftcitiesnetwork.tickers.type.ReportType;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import org.jetbrains.annotations.NotNull;

/**
 * Turns results into what a player reads. Every switch is exhaustive, so a new result case fails
 * to compile until it has a message. Whatever a player typed goes in through {@code value()},
 * which never parses it.
 *
 * <p>Methods taking {@code names} expect the current names of every player involved, looked up
 * once by the caller.
 */
public final class TicketReplies {

    private final MessageContainer messages;
    private final AtomicReference<TicketSettings> settings;
    private final AtomicReference<HelpMenuSettings> menu;

    public TicketReplies(@NotNull MessageContainer messages, @NotNull AtomicReference<TicketSettings> settings,
                         @NotNull AtomicReference<HelpMenuSettings> menu) {
        this.messages = messages;
        this.settings = settings;
        this.menu = menu;
    }

    public @NotNull Component open(@NotNull OpenResult result) {
        return switch (result) {
            case OpenResult.Opened opened -> message(MessageKeys.OPEN_CONFIRMED,
                    MessageContainer.value("position", String.valueOf(opened.position())),
                    MessageContainer.value("description", opened.ticket().description()));
            case OpenResult.AlreadyOpen already -> message(already.messageKey(),
                    stage(already.existing().map(Ticket::stage).orElse(TicketStage.WAITING)));
            case OpenResult.OnCooldown cooldown -> message(MessageKeys.OPEN_COOLDOWN,
                    MessageContainer.value("seconds", String.valueOf(cooldown.secondsLeft())));
            case OpenResult.NoStaff ignored -> message(MessageKeys.OPEN_NO_STAFF);
        };
    }

    /** The message for a request a ticket type refused, with the limit it names filled in. */
    public @NotNull Component invalid(@NotNull String messageKey) {
        String max = switch (messageKey) {
            case MessageKeys.OPEN_DESCRIPTION_TOO_LONG -> String.valueOf(this.settings.get().description().maxLength());
            case MessageKeys.OPEN_TOO_MANY_LINES -> String.valueOf(this.settings.get().description().maxLines());
            default -> "";
        };
        return message(messageKey, MessageContainer.value("max", max));
    }

    public @NotNull Component claim(@NotNull ClaimResult result, @NotNull Map<UUID, Optional<String>> names) {
        return switch (result) {
            case ClaimResult.Claimed claimed -> message(MessageKeys.CLAIM_CLAIMED, owner(claimed.ticket(), names));
            case ClaimResult.AlreadyClaimed ignored -> message(MessageKeys.CLAIM_ALREADY_CLAIMED);
            case ClaimResult.OwnTicket ignored -> message(MessageKeys.CLAIM_OWN_TICKET);
            case ClaimResult.AlreadyLeading ignored -> message(MessageKeys.CLAIM_ALREADY_LEADING);
            case ClaimResult.OwnTicketHandled ignored -> message(MessageKeys.CLAIM_OWN_TICKET_HANDLED);
            case ClaimResult.NotWaiting notWaiting -> message(MessageKeys.COMMON_TICKET_CHANGED, stage(notWaiting.stage()));
        };
    }

    public @NotNull Component next(@NotNull NextResult result, @NotNull Map<UUID, Optional<String>> names) {
        return switch (result) {
            case NextResult.Claimed claimed -> message(MessageKeys.CLAIM_CLAIMED, owner(claimed.ticket(), names));
            case NextResult.NoneWaiting ignored -> message(MessageKeys.CLAIM_NONE_WAITING);
            case NextResult.NoneOnline ignored -> message(MessageKeys.CLAIM_NONE_ONLINE);
            case NextResult.Refused refused -> claim(refused.reason(), names);
        };
    }

    public @NotNull Component select(@NotNull SelectResult result, @NotNull Map<UUID, Optional<String>> names) {
        return switch (result) {
            case SelectResult.Claimed claimed -> message(MessageKeys.CLAIM_CLAIMED, owner(claimed.ticket(), names));
            case SelectResult.UnknownPlayer unknown -> message(MessageKeys.COMMON_UNKNOWN_PLAYER,
                    MessageContainer.value("name", unknown.name()));
            case SelectResult.NotWaiting notWaiting -> message(MessageKeys.CLAIM_NOT_WAITING,
                    MessageContainer.value("owner", Names.display(notWaiting.owner(), names)));
            case SelectResult.Refused refused -> claim(refused.reason(), names);
        };
    }

    public @NotNull Component cancel(@NotNull CancelResult result) {
        return switch (result) {
            case CancelResult.Cancelled ignored -> message(MessageKeys.CANCEL_DONE);
            case CancelResult.NoTicket ignored -> message(MessageKeys.CANCEL_NONE);
            case CancelResult.NotCancellable notCancellable -> message(MessageKeys.CANCEL_NOT_WAITING,
                    stage(notCancellable.stage()));
        };
    }

    public @NotNull Component reject(@NotNull RejectResult result, @NotNull Map<UUID, Optional<String>> names) {
        return switch (result) {
            case RejectResult.Rejected rejected -> message(MessageKeys.REJECT_REJECTED, owner(rejected.ticket(), names));
            case RejectResult.NotWaiting notWaiting -> message(MessageKeys.COMMON_TICKET_CHANGED, stage(notWaiting.stage()));
        };
    }

    public @NotNull Component drop(@NotNull FinishResult result, @NotNull Map<UUID, Optional<String>> names) {
        return finish(result, MessageKeys.HANDLING_DROPPED, names);
    }

    public @NotNull Component close(@NotNull FinishResult result, @NotNull Map<UUID, Optional<String>> names) {
        return finish(result, MessageKeys.HANDLING_CLOSED, names);
    }

    private @NotNull Component finish(@NotNull FinishResult result, @NotNull String finishedKey,
                                      @NotNull Map<UUID, Optional<String>> names) {
        return switch (result) {
            case FinishResult.Finished finished -> message(finishedKey, owner(finished.ticket(), names));
            case FinishResult.NotLeading ignored -> message(MessageKeys.HANDLING_NOT_HANDLING);
            case FinishResult.NotInExpectedStage changed -> message(MessageKeys.COMMON_TICKET_CHANGED, stage(changed.stage()));
        };
    }

    public @NotNull Component status(@NotNull StatusResult result, @NotNull Map<UUID, Optional<String>> names) {
        return switch (result) {
            case StatusResult.NoTicket ignored -> message(MessageKeys.STATUS_NONE);
            case StatusResult.Waiting waiting -> message(MessageKeys.STATUS_WAITING,
                    MessageContainer.value("position", String.valueOf(waiting.position())));
            case StatusResult.InProgress inProgress -> message(MessageKeys.STATUS_IN_PROGRESS,
                    MessageContainer.value("staff", Names.display(inProgress.lead(), names)));
            case StatusResult.OnHold onHold -> onHold.party() == HoldParty.LEAD
                    ? message(MessageKeys.STATUS_ON_HOLD_LEAD,
                            MessageContainer.value("staff", onHold.ticket().lead()
                                    .map(lead -> Names.display(lead, names)).orElse("")),
                            MessageContainer.value("minutes", String.valueOf(onHold.minutesLeft())))
                    : message(MessageKeys.STATUS_ON_HOLD_OWNER);
            case StatusResult.Suspended ignored -> message(MessageKeys.STATUS_SUSPENDED);
            case StatusResult.Other other -> message(MessageKeys.STATUS_OTHER, stage(other.ticket().stage()));
            case StatusResult.StaffLeading leading -> message(MessageKeys.STATUS_STAFF_LEADING,
                    owner(leading.ticket(), names));
            case StatusResult.StaffIdle ignored -> message(MessageKeys.STATUS_STAFF_IDLE);
        };
    }

    /** The reply to a staff member asking to be taken to a ticket's owner. */
    public @NotNull Component moved(@NotNull MoveResult result, @NotNull String ownerName) {
        TagResolver owner = MessageContainer.value("owner", ownerName);
        return switch (result) {
            case MoveResult.Teleported ignored -> message(MessageKeys.HANDLING_TELEPORTED, owner);
            case MoveResult.Transferring transferring -> message(MessageKeys.HANDLING_TRANSFERRING, owner,
                    MessageContainer.value("server", transferring.server()));
            case MoveResult.OwnerOffline ignored -> message(MessageKeys.CLAIM_OWNER_OFFLINE, owner);
            case MoveResult.UnknownServer unknown -> message(MessageKeys.HANDLING_UNKNOWN_SERVER, owner,
                    MessageContainer.value("server", unknown.server()));
            case MoveResult.Unavailable ignored -> message(MessageKeys.HANDLING_OWNER_UNKNOWN, owner);
        };
    }

    /** The reply to a staff member asking to go back to where they were. */
    public @NotNull Component returned(@NotNull ReturnResult result) {
        return switch (result) {
            case ReturnResult.Returned ignored -> message(MessageKeys.HANDLING_RETURNED);
            case ReturnResult.Transferring transferring -> message(MessageKeys.HANDLING_RETURNING,
                    MessageContainer.value("server", transferring.server()));
            case ReturnResult.NoReturnPoint ignored -> message(MessageKeys.HANDLING_NO_RETURN);
            case ReturnResult.UnknownServer unknown -> message(MessageKeys.HANDLING_RETURN_UNKNOWN_SERVER,
                    MessageContainer.value("server", unknown.server()));
            case ReturnResult.PlaceGone ignored -> message(MessageKeys.HANDLING_RETURN_GONE);
        };
    }

    public @NotNull Component suspend(@NotNull SuspendResult result) {
        return switch (result) {
            case SuspendResult.Suspended ignored -> message(MessageKeys.SUSPEND_DONE);
            case SuspendResult.NothingToSuspend ignored -> message(MessageKeys.SUSPEND_NONE);
        };
    }

    public @NotNull Component resume(@NotNull ResumeResult result) {
        return switch (result) {
            case ResumeResult.Resumed resumed -> message(MessageKeys.RESUME_DONE,
                    MessageContainer.value("position", String.valueOf(resumed.position())));
            case ResumeResult.NothingToResume ignored -> message(MessageKeys.RESUME_NONE);
            case ResumeResult.StillHandling ignored -> message(MessageKeys.RESUME_STILL_HANDLING);
        };
    }

    /** @param playerName the player whose tickets were removed, as typed */
    public @NotNull Component removed(@NotNull List<RemovedTicket> removed, @NotNull String playerName) {
        if (removed.isEmpty()) {
            return message(MessageKeys.REMOVE_NONE, MessageContainer.value("player", playerName));
        }
        return message(MessageKeys.REMOVE_DONE, MessageContainer.value("count", String.valueOf(removed.size())),
                MessageContainer.value("player", playerName));
    }

    /** The reply to someone changing their own duty. */
    public @NotNull Component duty(@NotNull DutyResult result) {
        return switch (result) {
            case DutyResult.OffDuty off -> message(MessageKeys.DUTY_NOW_OFF,
                    MessageContainer.value("duration", Times.duration(off.duration())),
                    MessageContainer.value("until", Times.format(off.until(), this.settings.get().zone())));
            case DutyResult.OnDuty ignored -> message(MessageKeys.DUTY_NOW_ON);
            case DutyResult.AlreadyOnDuty ignored -> message(MessageKeys.DUTY_ALREADY_ON);
            case DutyResult.StillLeading ignored -> message(MessageKeys.DUTY_STILL_LEADING);
            case DutyResult.InvalidDuration invalid -> message(MessageKeys.DUTY_INVALID_DURATION,
                    MessageContainer.value("input", invalid.input()));
        };
    }

    /** The reply to someone taking another staff member off duty. */
    public @NotNull Component dutyOther(@NotNull DutyResult result, @NotNull String staffName) {
        return switch (result) {
            case DutyResult.OffDuty off -> message(MessageKeys.DUTY_OTHER_OFF,
                    MessageContainer.value("staff", staffName),
                    MessageContainer.value("duration", Times.duration(off.duration())));
            case DutyResult.StillLeading ignored -> message(MessageKeys.DUTY_OTHER_STILL_LEADING,
                    MessageContainer.value("staff", staffName));
            default -> duty(result);
        };
    }

    public @NotNull List<Component> dutyList(@NotNull List<StaffDutyEntry> offDuty,
                                             @NotNull Map<UUID, Optional<String>> names) {
        if (offDuty.isEmpty()) {
            return List.of(message(MessageKeys.DUTY_LIST_EMPTY));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.DUTY_LIST_HEADER));
        for (StaffDutyEntry entry : offDuty) {
            lines.add(message(MessageKeys.DUTY_LIST_ROW,
                    MessageContainer.value("staff", Names.display(entry.staff(), names)),
                    MessageContainer.value("until", Times.format(entry.until(), this.settings.get().zone()))));
        }
        return lines;
    }

    public @NotNull List<Component> stats(@NotNull StatsResult stats) {
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.STATS_HEADER));
        lines.add(count(MessageKeys.STATS_WAITING, stats.waiting()));
        lines.add(count(MessageKeys.STATS_IN_PROGRESS, stats.inProgress()));
        lines.add(count(MessageKeys.STATS_TODAY, stats.finishedToday()));
        lines.add(count(MessageKeys.STATS_ALL_TIME, stats.finishedAllTime()));
        return lines;
    }

    /** The queue as chat lines, for staff who prefer it and for the console. */
    public @NotNull List<Component> queue(@NotNull QueuePage page, @NotNull Map<UUID, Optional<String>> names) {
        if (page.entries().isEmpty()) {
            return List.of(message(MessageKeys.LIST_EMPTY));
        }
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.LIST_HEADER, MessageContainer.value("page", String.valueOf(page.page())),
                MessageContainer.value("pages", String.valueOf(page.pages()))));
        for (QueueEntry entry : page.entries()) {
            Ticket ticket = entry.ticket();
            String key = ticket.stage() == TicketStage.SUSPENDED ? MessageKeys.LIST_SUSPENDED_ROW : MessageKeys.LIST_ROW;
            lines.add(message(key,
                    MessageContainer.value("position", String.valueOf(entry.position())),
                    MessageContainer.value("time", Times.format(ticket.openedTime(), this.settings.get().zone())),
                    MessageContainer.markup("online",
                            message(entry.ownerOnline() ? MessageKeys.LIST_ONLINE : MessageKeys.LIST_OFFLINE)),
                    owner(ticket, names),
                    MessageContainer.value("server", entry.ownerServer()
                            .orElseGet(() -> this.messages.plaintextMessageFor(MessageKeys.LIST_NO_SERVER))),
                    MessageContainer.markup("category", this.menu.get().categoryLabel(ticket.category())),
                    MessageContainer.value("description", ticket.description())));
        }
        return lines;
    }

    /**
     * Everything about one ticket.
     *
     * @param typeData what the ticket's type adds, as its event data: for a report, who was reported
     */
    public @NotNull List<Component> info(@NotNull Ticket ticket, @NotNull Map<UUID, Optional<String>> names,
                                         @NotNull Map<String, String> typeData) {
        List<Component> lines = new ArrayList<>();
        lines.add(message(MessageKeys.INFO_HEADER, MessageContainer.value("id", String.valueOf(ticket.id()))));
        lines.add(message(MessageKeys.INFO_OWNER, owner(ticket, names)));
        lines.add(message(MessageKeys.INFO_TYPE, MessageContainer.value("type", ticket.type()),
                MessageContainer.markup("category", this.menu.get().categoryLabel(ticket.category()))));
        lines.add(message(MessageKeys.INFO_OPENED,
                MessageContainer.value("time", Times.format(ticket.openedTime(), this.settings.get().zone())),
                MessageContainer.value("server", ticket.originServer())));
        lines.add(message(MessageKeys.INFO_DESCRIPTION, MessageContainer.value("description", ticket.description())));
        Optional.ofNullable(typeData.get(ReportType.REPORTED_FIELD)).map(UUID::fromString).ifPresent(reported ->
                lines.add(message(MessageKeys.REPORT_REPORTED_LINE,
                        MessageContainer.value("reported", Names.display(reported, names)))));
        return lines;
    }

    public @NotNull List<Component> help(boolean staff) {
        return staff ? List.of(message(MessageKeys.HELP_TEXT_PLAYER), message(MessageKeys.HELP_TEXT_STAFF))
                : List.of(message(MessageKeys.HELP_TEXT_PLAYER));
    }

    public @NotNull Component about(@NotNull String version, @NotNull String authors) {
        return message(MessageKeys.ABOUT, MessageContainer.value("version", version),
                MessageContainer.value("authors", authors));
    }

    /** A message with no placeholders, by key. */
    public @NotNull Component message(@NotNull String key, @NotNull TagResolver... placeholders) {
        return this.messages.messageFor(key, placeholders);
    }

    /** The stage as its own wording, for a {@code <stage>} placeholder. */
    public @NotNull TagResolver stage(@NotNull TicketStage stage) {
        String key = switch (stage) {
            case WAITING -> MessageKeys.STAGE_WAITING;
            case SUSPENDED -> MessageKeys.STAGE_SUSPENDED;
            case IN_PROGRESS -> MessageKeys.STAGE_IN_PROGRESS;
            case ON_HOLD -> MessageKeys.STAGE_ON_HOLD;
            case FINISHED -> MessageKeys.STAGE_FINISHED;
        };
        return MessageContainer.markup("stage", this.messages.messageFor(key));
    }

    private static @NotNull TagResolver owner(@NotNull Ticket ticket, @NotNull Map<UUID, Optional<String>> names) {
        return MessageContainer.value("owner", Names.display(ticket.owner(), names));
    }

    private @NotNull Component count(@NotNull String key, int count) {
        return message(key, MessageContainer.value("count", String.valueOf(count)));
    }
}
