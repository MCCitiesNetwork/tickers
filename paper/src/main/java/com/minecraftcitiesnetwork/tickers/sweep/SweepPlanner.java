package com.minecraftcitiesnetwork.tickers.sweep;

import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Decides what the sweeper should do about tickets being handled. Pure, so it tests without a server. */
public final class SweepPlanner {

    private SweepPlanner() {
    }

    public static @NotNull List<SweepAction> plan(@NotNull SweepInput input, @NotNull TicketSettings settings) {
        List<SweepAction> actions = new ArrayList<>();
        for (HandledTicket handled : input.handled()) {
            Optional<SweepAction> action = handled.hold().isPresent()
                    ? forHeld(handled, handled.hold().get(), input, settings)
                    : forInProgress(handled, input, settings);
            action.ifPresent(actions::add);
        }
        return actions;
    }

    private static @NotNull Optional<SweepAction> forInProgress(@NotNull HandledTicket handled,
                                                                @NotNull SweepInput input,
                                                                @NotNull TicketSettings settings) {
        Instant deadline = input.now().plusSeconds(settings.hold().graceSeconds());
        // The lead is checked first: when both are away, it is the lead the owner is waiting on.
        Optional<UUID> lead = handled.ticket().lead();
        if (lead.isPresent() && awayPastDebounce(lead.get(), input, settings)) {
            return Optional.of(new SweepAction.Hold(handled.ticket().id(), HoldParty.LEAD, deadline));
        }
        if (awayPastDebounce(handled.ticket().owner(), input, settings)) {
            return Optional.of(new SweepAction.Hold(handled.ticket().id(), HoldParty.OWNER, deadline));
        }
        return Optional.empty();
    }

    private static @NotNull Optional<SweepAction> forHeld(@NotNull HandledTicket handled, @NotNull HoldInfo hold,
                                                          @NotNull SweepInput input,
                                                          @NotNull TicketSettings settings) {
        long ticketId = handled.ticket().id();
        Optional<UUID> absent = hold.party() == HoldParty.LEAD ? handled.ticket().lead()
                : Optional.of(handled.ticket().owner());
        if (absent.isPresent() && input.present().contains(absent.get())) {
            return Optional.of(new SweepAction.Resume(ticketId));
        }
        if (!input.now().isBefore(hold.deadline())) {
            return Optional.of(new SweepAction.Requeue(ticketId));
        }
        Instant lastTold = hold.lastNotice().orElse(hold.startedTime());
        if (!lastTold.plusSeconds(settings.hold().noticeSeconds()).isAfter(input.now())) {
            return Optional.of(new SweepAction.HoldNotice(ticketId));
        }
        return Optional.empty();
    }

    /**
     * Whether a player has been gone long enough to count as disconnected. Someone switching
     * servers is gone for a few seconds, which is under the debounce.
     */
    private static boolean awayPastDebounce(@NotNull UUID player, @NotNull SweepInput input,
                                            @NotNull TicketSettings settings) {
        if (input.present().contains(player)) {
            return false;
        }
        Instant since = input.awaySince().get(player);
        return since != null && !since.plusSeconds(settings.awayDebounceSeconds()).isAfter(input.now());
    }
}
