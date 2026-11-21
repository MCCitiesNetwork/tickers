package com.minecraftcitiesnetwork.tickers.storage;

import java.io.Closeable;
import org.apache.ibatis.session.SqlSession;
import org.jetbrains.annotations.NotNull;

/** Typed access to the mappers of one unit of work. Always used in try-with-resources. */
public interface SqlSessionWrapper extends Closeable {

    @NotNull SqlSession session();

    @NotNull TicketMapper ticketMapper();

    @NotNull TicketHandlerMapper ticketHandlerMapper();

    @NotNull TicketResolutionMapper ticketResolutionMapper();

    @NotNull TicketReportMapper ticketReportMapper();

    @NotNull CooldownMapper cooldownMapper();

    @NotNull PlayerProfileMapper playerProfileMapper();

    @NotNull TicketCreditMapper ticketCreditMapper();

    @NotNull StatsResetMapper statsResetMapper();

    @NotNull ShopBalanceMapper shopBalanceMapper();

    @NotNull PointLedgerMapper pointLedgerMapper();

    @NotNull TicketHoldMapper ticketHoldMapper();

    @NotNull TicketSuspensionMapper ticketSuspensionMapper();

    @NotNull StaffDutyMapper staffDutyMapper();

    @NotNull MentorshipMapper mentorshipMapper();

    @NotNull ReturnPointMapper returnPointMapper();

    @NotNull TranscriptLineMapper transcriptLineMapper();

    @NotNull ChatReturnMapper chatReturnMapper();

    @Override
    void close();
}
