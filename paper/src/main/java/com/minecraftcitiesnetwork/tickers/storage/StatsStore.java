package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.api.TicketOutcome;
import com.minecraftcitiesnetwork.tickers.stats.HistoryEntry;
import com.minecraftcitiesnetwork.tickers.stats.StaffStats;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** Reads staff stats and the history of finished tickets. Every method blocks. */
public final class StatsStore {

    private static final String KIND_RESOLVED = "RESOLVED";
    private static final String KIND_REJECTED = "REJECTED";

    private final MariaDatabase database;

    public StatsStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    public @NotNull StaffStats staffStats(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return new StaffStats(staff, session.ticketCreditMapper().countKind(staff, KIND_RESOLVED),
                    session.ticketCreditMapper().countKind(staff, KIND_REJECTED));
        }
    }

    /** Staff with at least one finished ticket since their reset: the highest total first. */
    public @NotNull List<StaffStats> leaderboard(int limit) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketCreditMapper().leaderboard(limit).stream()
                    .map(row -> new StaffStats(row.staffUuid(), row.resolved(), row.rejected())).toList();
        }
    }

    public int finishedCount() {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketResolutionMapper().countFinished();
        }
    }

    /** Finished tickets, newest first. */
    public @NotNull List<HistoryEntry> history(int offset, int limit) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            List<HistoryEntry> entries = new ArrayList<>();
            for (TicketResolutionEntity resolution : session.ticketResolutionMapper().selectFinishedPage(offset, limit)) {
                toEntry(session, resolution).ifPresent(entries::add);
            }
            return entries;
        }
    }

    /** One finished ticket; empty when the ticket does not exist or is still open. */
    public @NotNull Optional<HistoryEntry> entry(long ticketId) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketResolutionMapper().selectByTicket(ticketId)
                    .flatMap(resolution -> toEntry(session, resolution));
        }
    }

    private static @NotNull Optional<HistoryEntry> toEntry(@NotNull SqlSessionWrapper session,
                                                           @NotNull TicketResolutionEntity resolution) {
        Optional<TicketEntity> ticket = session.ticketMapper().selectById(resolution.ticketId());
        if (ticket.isEmpty()) {
            return Optional.empty();
        }
        Set<UUID> handlers = new LinkedHashSet<>();
        for (TicketHandlerEntity handler : session.ticketHandlerMapper().selectAllOf(resolution.ticketId())) {
            handlers.add(handler.staffUuid());
        }
        return Optional.of(new HistoryEntry(TicketRepository.toTicket(session, ticket.get()),
                TicketOutcome.valueOf(resolution.outcome()), resolution.finishedTime(),
                Optional.ofNullable(resolution.finishedByUuid()), List.copyOf(handlers),
                Optional.ofNullable(resolution.rejectReason())));
    }

    /**
     * Starts a staff member's stats again from zero. Nothing is deleted: only credits earned after
     * this moment count from now on.
     *
     * @param by who reset them; null for the console
     */
    public void reset(@NotNull UUID staff, @Nullable UUID by, @NotNull Instant when) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            session.statsResetMapper().upsert(staff, when, by);
        }
    }
}
