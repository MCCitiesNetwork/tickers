package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;

public interface MariaTicketHoldMapper extends TicketHoldMapper {

    @Override
    @Insert("""
            INSERT INTO TicketHold (ticketId, party, startedTime, deadline)
            VALUES (#{ticketId}, #{party}, #{startedTime}, #{deadline})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("party") @NotNull String party,
                @Param("startedTime") @NotNull Instant startedTime, @Param("deadline") @NotNull Instant deadline);

    @Override
    @Delete("""
            DELETE FROM TicketHold
            WHERE ticketId = #{ticketId}
            """)
    int delete(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT ticketId, party, startedTime, deadline, lastNoticeTime
            FROM TicketHold
            WHERE ticketId = #{ticketId}
            """)
    @ConstructorArgs({
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "party", javaType = String.class),
            @Arg(column = "startedTime", javaType = Instant.class),
            @Arg(column = "deadline", javaType = Instant.class),
            @Arg(column = "lastNoticeTime", javaType = Instant.class)
    })
    @NotNull Optional<TicketHoldEntity> selectByTicket(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT ticketId, party, startedTime, deadline, lastNoticeTime
            FROM TicketHold
            ORDER BY deadline, ticketId
            """)
    @ConstructorArgs({
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "party", javaType = String.class),
            @Arg(column = "startedTime", javaType = Instant.class),
            @Arg(column = "deadline", javaType = Instant.class),
            @Arg(column = "lastNoticeTime", javaType = Instant.class)
    })
    @NotNull List<TicketHoldEntity> selectAll();

    @Override
    @Update("""
            UPDATE TicketHold
            SET lastNoticeTime = #{when}
            WHERE ticketId = #{ticketId}
            """)
    int touchNotice(@Param("ticketId") long ticketId, @Param("when") @NotNull Instant when);

    @Override
    @Update("""
            UPDATE TicketHold
            SET lastNoticeTime = #{when}
            WHERE ticketId = #{ticketId}
            AND COALESCE(lastNoticeTime, startedTime) <= #{notAfter}
            """)
    int claimNotice(@Param("ticketId") long ticketId, @Param("when") @NotNull Instant when,
                    @Param("notAfter") @NotNull Instant notAfter);
}
