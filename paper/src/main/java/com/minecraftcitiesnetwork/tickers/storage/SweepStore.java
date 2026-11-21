package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.sweep.HandledTicket;
import com.minecraftcitiesnetwork.tickers.sweep.HoldInfo;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;

/** What the sweeper reads, and the one thing it writes that is not a stage change. Every method blocks. */
public final class SweepStore {

    private static final List<String> HANDLED_STAGES = List.of(TicketStage.IN_PROGRESS.name(),
            TicketStage.ON_HOLD.name());

    private final MariaDatabase database;

    public SweepStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    /** Every ticket someone is handling, with its hold when it is on hold. */
    public @NotNull List<HandledTicket> handled() {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            List<HandledTicket> handled = new ArrayList<>();
            for (TicketEntity entity : session.ticketMapper().selectQueue(HANDLED_STAGES, null, null, 0,
                    Integer.MAX_VALUE)) {
                Optional<HoldInfo> hold = session.ticketHoldMapper().selectByTicket(entity.id())
                        .map(row -> new HoldInfo(HoldParty.valueOf(row.party()), row.startedTime(), row.deadline(),
                                Optional.ofNullable(row.lastNoticeTime())));
                handled.add(new HandledTicket(TicketRepository.toTicket(session, entity), hold));
            }
            return handled;
        }
    }

    /**
     * Claims the right to send a hold's next reminder.
     *
     * @param notAfter the latest time the previous reminder may have been sent for this one to be due
     * @return whether this call won, so this server sends it
     */
    public boolean claimNotice(long ticketId, @NotNull Instant now, @NotNull Instant notAfter) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketHoldMapper().claimNotice(ticketId, now, notAfter) == 1;
        }
    }

    public int waitingCount() {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().countByStage(TicketStage.WAITING.name());
        }
    }
}
