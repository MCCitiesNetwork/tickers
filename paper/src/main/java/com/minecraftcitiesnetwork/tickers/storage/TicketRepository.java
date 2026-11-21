package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.api.Ticket;
import com.minecraftcitiesnetwork.tickers.api.TicketStage;
import com.minecraftcitiesnetwork.tickers.sweep.HoldInfo;
import com.minecraftcitiesnetwork.tickers.ticket.HoldParty;
import com.minecraftcitiesnetwork.tickers.type.HelpType;
import com.minecraftcitiesnetwork.tickers.type.TicketType;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** The read side of tickets. Every method blocks: call it from the database executor. */
public final class TicketRepository {

    /** The stages that make up the queue staff see: suspended tickets keep their place in it. */
    static final List<String> QUEUE_STAGES = List.of(TicketStage.WAITING.name(), TicketStage.SUSPENDED.name());

    private static final String ROLE_HELPER = "HELPER";

    private final MariaDatabase database;

    public TicketRepository(@NotNull MariaDatabase database) {
        this.database = database;
    }

    public @NotNull Optional<Ticket> byId(long id) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().selectById(id).map(entity -> toTicket(session, entity));
        }
    }

    /** The ticket this staff member is leading right now. */
    public @NotNull Optional<Ticket> ledBy(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketHandlerMapper().selectActiveLeadTicket(staff)
                    .flatMap(id -> session.ticketMapper().selectById(id))
                    .map(entity -> toTicket(session, entity));
        }
    }

    public @NotNull Optional<Ticket> openHelpTicketOf(@NotNull UUID owner) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().selectOpenByOwnerAndType(owner, HelpType.ID)
                    .map(entity -> toTicket(session, entity));
        }
    }

    public @NotNull List<Ticket> openTicketsOf(@NotNull UUID owner) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().selectOpenByOwner(owner).stream()
                    .map(entity -> toTicket(session, entity)).toList();
        }
    }

    /** One slice of the queue, oldest first, optionally narrowed to a category or a type. */
    public @NotNull List<Ticket> queue(int offset, int limit, @NotNull Optional<String> category,
                                       @NotNull Optional<String> type) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().selectQueue(QUEUE_STAGES, category.orElse(null), type.orElse(null),
                    offset, limit).stream().map(entity -> toTicket(session, entity)).toList();
        }
    }

    public int queueCount(@NotNull Optional<String> category, @NotNull Optional<String> type) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().countQueue(QUEUE_STAGES, category.orElse(null), type.orElse(null));
        }
    }

    public int countIn(@NotNull TicketStage stage) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().countByStage(stage.name());
        }
    }

    /** The ticket's 1-based place in the queue. */
    public int position(long id) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketMapper().positionOf(id);
        }
    }

    public int finishedSince(@NotNull Instant since) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketResolutionMapper().countFinishedSince(since);
        }
    }

    public int finishedAllTime() {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketResolutionMapper().countFinished();
        }
    }

    /** The type's own details of a ticket; empty when the ticket has none stored. */
    public <D> @NotNull Optional<D> details(@NotNull TicketType<D> type, long ticketId) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return type.loadDetails(session, ticketId);
        }
    }

    /** The staff helping on a ticket right now, in the order they joined. Its lead is not one of them. */
    public @NotNull List<UUID> helpersOf(long ticketId) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketHandlerMapper().selectActiveOf(ticketId).stream()
                    .filter(row -> ROLE_HELPER.equals(row.role())).map(TicketHandlerEntity::staffUuid).toList();
        }
    }

    /** The tickets this staff member is helping on right now, longest first. */
    public @NotNull List<Ticket> helpingOn(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketHandlerMapper().selectActiveHelping(staff).stream()
                    .flatMap(id -> session.ticketMapper().selectById(id).stream())
                    .map(entity -> toTicket(session, entity)).toList();
        }
    }

    /** Why and until when a ticket is on hold; empty when it is not. */
    public @NotNull Optional<HoldInfo> holdOf(long ticketId) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.ticketHoldMapper().selectByTicket(ticketId).map(TicketRepository::toHold);
        }
    }

    static @NotNull HoldInfo toHold(@NotNull TicketHoldEntity row) {
        return new HoldInfo(HoldParty.valueOf(row.party()), row.startedTime(), row.deadline(),
                Optional.ofNullable(row.lastNoticeTime()));
    }

    static @NotNull Ticket toTicket(@NotNull SqlSessionWrapper session, @NotNull TicketEntity entity) {
        Optional<UUID> lead = session.ticketHandlerMapper().selectActiveLeadOf(entity.id());
        return new Ticket(entity.id(), entity.type(), entity.category(), entity.ownerUuid(), entity.description(),
                entity.originServer(), entity.openedTime(), TicketStage.valueOf(entity.stage()), lead);
    }
}
