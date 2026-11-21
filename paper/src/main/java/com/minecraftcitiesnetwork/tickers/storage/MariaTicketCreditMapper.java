package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface MariaTicketCreditMapper extends TicketCreditMapper {

    @Override
    @Insert("""
            INSERT INTO TicketCredit (ticketId, staffUuid, role)
            VALUES (#{ticketId}, #{staffUuid}, #{role})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("staffUuid") @NotNull UUID staffUuid,
                @Param("role") @NotNull String role);

    @Override
    @Select("""
            SELECT staffUuid
            FROM TicketCredit
            WHERE ticketId = #{ticketId}
            ORDER BY role, staffUuid
            """)
    @NotNull List<UUID> selectStaff(@Param("ticketId") long ticketId);

    @Override
    @Update("""
            UPDATE TicketCredit
            SET rating = #{rating},
                ratedTime = #{ratedTime}
            WHERE ticketId = #{ticketId}
            """)
    int rate(@Param("ticketId") long ticketId, @Param("rating") @Nullable String rating,
             @Param("ratedTime") @NotNull Instant ratedTime);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM TicketCredit c
            LEFT JOIN StatsReset r ON r.staffUuid = c.staffUuid
            WHERE c.staffUuid = #{staffUuid}
            AND c.rating = #{rating}
            AND (r.resetTime IS NULL OR c.ratedTime > r.resetTime)
            """)
    int countRated(@Param("staffUuid") @NotNull UUID staffUuid, @Param("rating") @NotNull String rating);

    @Override
    @Select("""
            SELECT c.staffUuid AS staffUuid,
                   SUM(c.rating = 'UP') AS up,
                   SUM(c.rating = 'DOWN') AS down
            FROM TicketCredit c
            LEFT JOIN StatsReset r ON r.staffUuid = c.staffUuid
            WHERE c.rating IS NOT NULL
            AND (r.resetTime IS NULL OR c.ratedTime > r.resetTime)
            GROUP BY c.staffUuid
            ORDER BY up DESC, SUM(c.rating = 'UP') / COUNT(*) DESC, c.staffUuid
            LIMIT #{limit}
            """)
    @ConstructorArgs({
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "up", javaType = int.class),
            @Arg(column = "down", javaType = int.class)
    })
    @NotNull List<StaffCountsEntity> leaderboard(@Param("limit") int limit);
}
