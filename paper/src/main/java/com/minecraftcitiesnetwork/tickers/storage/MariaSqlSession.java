package com.minecraftcitiesnetwork.tickers.storage;

import org.apache.ibatis.session.SqlSession;
import org.jetbrains.annotations.NotNull;

public record MariaSqlSession(@NotNull SqlSession session) implements SqlSessionWrapper {

    @Override
    public @NotNull TicketMapper ticketMapper() {
        return this.session.getMapper(MariaTicketMapper.class);
    }

    @Override
    public @NotNull TicketHandlerMapper ticketHandlerMapper() {
        return this.session.getMapper(MariaTicketHandlerMapper.class);
    }

    @Override
    public @NotNull TicketResolutionMapper ticketResolutionMapper() {
        return this.session.getMapper(MariaTicketResolutionMapper.class);
    }

    @Override
    public @NotNull TicketReportMapper ticketReportMapper() {
        return this.session.getMapper(MariaTicketReportMapper.class);
    }

    @Override
    public @NotNull CooldownMapper cooldownMapper() {
        return this.session.getMapper(MariaCooldownMapper.class);
    }

    @Override
    public @NotNull PlayerProfileMapper playerProfileMapper() {
        return this.session.getMapper(MariaPlayerProfileMapper.class);
    }

    @Override
    public @NotNull TicketCreditMapper ticketCreditMapper() {
        return this.session.getMapper(MariaTicketCreditMapper.class);
    }

    @Override
    public @NotNull StatsResetMapper statsResetMapper() {
        return this.session.getMapper(MariaStatsResetMapper.class);
    }

    @Override
    public @NotNull ShopBalanceMapper shopBalanceMapper() {
        return this.session.getMapper(MariaShopBalanceMapper.class);
    }

    @Override
    public @NotNull PointLedgerMapper pointLedgerMapper() {
        return this.session.getMapper(MariaPointLedgerMapper.class);
    }

    @Override
    public @NotNull TicketHoldMapper ticketHoldMapper() {
        return this.session.getMapper(MariaTicketHoldMapper.class);
    }

    @Override
    public @NotNull TicketSuspensionMapper ticketSuspensionMapper() {
        return this.session.getMapper(MariaTicketSuspensionMapper.class);
    }

    @Override
    public @NotNull StaffDutyMapper staffDutyMapper() {
        return this.session.getMapper(MariaStaffDutyMapper.class);
    }

    @Override
    public @NotNull MentorshipMapper mentorshipMapper() {
        return this.session.getMapper(MariaMentorshipMapper.class);
    }

    @Override
    public @NotNull ReturnPointMapper returnPointMapper() {
        return this.session.getMapper(MariaReturnPointMapper.class);
    }

    @Override
    public @NotNull TranscriptLineMapper transcriptLineMapper() {
        return this.session.getMapper(MariaTranscriptLineMapper.class);
    }

    @Override
    public @NotNull ChatReturnMapper chatReturnMapper() {
        return this.session.getMapper(MariaChatReturnMapper.class);
    }

    @Override
    public void close() {
        this.session.close();
    }
}
