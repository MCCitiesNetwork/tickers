package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaTicketReportMapper extends TicketReportMapper {

    @Override
    @Insert("""
            INSERT INTO TicketReport (ticketId, reportedUuid)
            VALUES (#{ticketId}, #{reportedUuid})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("reportedUuid") @NotNull UUID reportedUuid);

    @Override
    @Select("""
            SELECT reportedUuid
            FROM TicketReport
            WHERE ticketId = #{ticketId}
            """)
    @NotNull Optional<UUID> selectReported(@Param("ticketId") long ticketId);
}
