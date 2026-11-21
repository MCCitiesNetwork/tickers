package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaTicketCreditMapper extends TicketCreditMapper {

    @Override
    @Insert("""
            INSERT INTO TicketCredit (ticketId, staffUuid, role, kind, creditedTime)
            VALUES (#{ticketId}, #{staffUuid}, #{role}, #{kind}, #{creditedTime})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("staffUuid") @NotNull UUID staffUuid,
                @Param("role") @NotNull String role, @Param("kind") @NotNull String kind,
                @Param("creditedTime") @NotNull Instant creditedTime);

    @Override
    @Select("""
            SELECT staffUuid
            FROM TicketCredit
            WHERE ticketId = #{ticketId}
            ORDER BY role, staffUuid
            """)
    @NotNull List<UUID> selectStaff(@Param("ticketId") long ticketId);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM TicketCredit c
            LEFT JOIN StatsReset r ON r.staffUuid = c.staffUuid
            WHERE c.staffUuid = #{staffUuid}
            AND c.kind = #{kind}
            AND (r.resetTime IS NULL OR c.creditedTime > r.resetTime)
            """)
    int countKind(@Param("staffUuid") @NotNull UUID staffUuid, @Param("kind") @NotNull String kind);

    @Override
    @Select("""
            SELECT c.staffUuid AS staffUuid,
                   SUM(c.kind = 'RESOLVED') AS resolved,
                   SUM(c.kind = 'REJECTED') AS rejected
            FROM TicketCredit c
            LEFT JOIN StatsReset r ON r.staffUuid = c.staffUuid
            WHERE r.resetTime IS NULL OR c.creditedTime > r.resetTime
            GROUP BY c.staffUuid
            ORDER BY COUNT(*) DESC, resolved DESC, c.staffUuid
            LIMIT #{limit}
            """)
    @ConstructorArgs({
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "resolved", javaType = int.class),
            @Arg(column = "rejected", javaType = int.class)
    })
    @NotNull List<StaffCountsEntity> leaderboard(@Param("limit") int limit);
}
