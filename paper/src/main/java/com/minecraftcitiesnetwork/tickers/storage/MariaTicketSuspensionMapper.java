package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaTicketSuspensionMapper extends TicketSuspensionMapper {

    @Override
    @Insert("""
            INSERT INTO TicketSuspension (ticketId, mode, startedTime)
            VALUES (#{ticketId}, #{mode}, #{startedTime})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("mode") @NotNull String mode,
                @Param("startedTime") @NotNull Instant startedTime);

    @Override
    @Delete("""
            DELETE FROM TicketSuspension
            WHERE ticketId = #{ticketId}
            """)
    int delete(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT mode
            FROM TicketSuspension
            WHERE ticketId = #{ticketId}
            """)
    @NotNull Optional<String> selectMode(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT s.ticketId
            FROM TicketSuspension s
            JOIN Ticket t ON t.id = s.ticketId
            WHERE s.mode = 'AUTO'
            AND t.stage = 'SUSPENDED'
            AND NOT EXISTS (
                SELECT 1
                FROM TicketHandler h
                WHERE h.staffUuid = t.ownerUuid
                AND h.leftTime IS NULL
            )
            ORDER BY s.ticketId
            """)
    @NotNull List<Long> selectAutoResumable();
}
