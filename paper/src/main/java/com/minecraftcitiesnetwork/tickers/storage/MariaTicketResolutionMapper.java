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
import org.jetbrains.annotations.NotNull;

public interface MariaTicketResolutionMapper extends TicketResolutionMapper {

    @Override
    @Insert("""
            INSERT INTO TicketResolution (ticketId, outcome, finishedTime, finishedByUuid, rejectReason)
            VALUES (#{resolution.ticketId}, #{resolution.outcome}, #{resolution.finishedTime},
                    #{resolution.finishedByUuid}, #{resolution.rejectReason})
            """)
    void insert(@Param("resolution") @NotNull TicketResolutionEntity resolution);

    @Override
    @Select("""
            SELECT ticketId, outcome, finishedTime, finishedByUuid, rejectReason
            FROM TicketResolution
            WHERE ticketId = #{ticketId}
            """)
    @ConstructorArgs({
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "outcome", javaType = String.class),
            @Arg(column = "finishedTime", javaType = Instant.class),
            @Arg(column = "finishedByUuid", javaType = UUID.class),
            @Arg(column = "rejectReason", javaType = String.class)
    })
    @NotNull Optional<TicketResolutionEntity> selectByTicket(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM TicketResolution
            WHERE finishedTime >= #{since}
            """)
    int countFinishedSince(@Param("since") @NotNull Instant since);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM TicketResolution
            """)
    int countFinished();

    @Override
    @Select("""
            SELECT ticketId, outcome, finishedTime, finishedByUuid, rejectReason
            FROM TicketResolution
            ORDER BY finishedTime DESC, ticketId DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "outcome", javaType = String.class),
            @Arg(column = "finishedTime", javaType = Instant.class),
            @Arg(column = "finishedByUuid", javaType = UUID.class),
            @Arg(column = "rejectReason", javaType = String.class)
    })
    @NotNull List<TicketResolutionEntity> selectFinishedPage(@Param("offset") int offset, @Param("limit") int limit);
}
