package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;

public interface MariaTicketHandlerMapper extends TicketHandlerMapper {

    @Override
    @Insert("""
            INSERT INTO TicketHandler (ticketId, staffUuid, role, joinedTime)
            VALUES (#{ticketId}, #{staffUuid}, #{role}, #{joinedTime})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("staffUuid") @NotNull UUID staffUuid,
                @Param("role") @NotNull String role, @Param("joinedTime") @NotNull Instant joinedTime);

    @Override
    @Select("""
            SELECT staffUuid
            FROM TicketHandler
            WHERE activeLeadTicket = #{ticketId}
            """)
    @NotNull Optional<UUID> selectActiveLeadOf(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT ticketId
            FROM TicketHandler
            WHERE activeLeadStaff = #{staffUuid}
            """)
    @NotNull Optional<Long> selectActiveLeadTicket(@Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Select("""
            SELECT id, ticketId, staffUuid, role, joinedTime, leftTime
            FROM TicketHandler
            WHERE ticketId = #{ticketId}
            AND leftTime IS NULL
            ORDER BY joinedTime, id
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "role", javaType = String.class),
            @Arg(column = "joinedTime", javaType = Instant.class),
            @Arg(column = "leftTime", javaType = Instant.class)
    })
    @NotNull List<TicketHandlerEntity> selectActiveOf(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT id, ticketId, staffUuid, role, joinedTime, leftTime
            FROM TicketHandler
            WHERE ticketId = #{ticketId}
            ORDER BY joinedTime, id
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "role", javaType = String.class),
            @Arg(column = "joinedTime", javaType = Instant.class),
            @Arg(column = "leftTime", javaType = Instant.class)
    })
    @NotNull List<TicketHandlerEntity> selectAllOf(@Param("ticketId") long ticketId);

    @Override
    @Update("""
            UPDATE TicketHandler
            SET leftTime = #{leftTime}
            WHERE ticketId = #{ticketId}
            AND leftTime IS NULL
            """)
    int closeAll(@Param("ticketId") long ticketId, @Param("leftTime") @NotNull Instant leftTime);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM TicketHandler
            WHERE staffUuid = #{staffUuid}
            AND leftTime IS NULL
            """)
    int countActiveBy(@Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Update("""
            UPDATE TicketHandler
            SET leftTime = #{leftTime}
            WHERE ticketId = #{ticketId}
            AND staffUuid = #{staffUuid}
            AND leftTime IS NULL
            """)
    int leave(@Param("ticketId") long ticketId, @Param("staffUuid") @NotNull UUID staffUuid,
              @Param("leftTime") @NotNull Instant leftTime);

    @Override
    @Select("""
            SELECT ticketId
            FROM TicketHandler
            WHERE staffUuid = #{staffUuid}
            AND role = 'HELPER'
            AND leftTime IS NULL
            ORDER BY joinedTime, id
            """)
    @NotNull List<Long> selectActiveHelping(@Param("staffUuid") @NotNull UUID staffUuid);
}
