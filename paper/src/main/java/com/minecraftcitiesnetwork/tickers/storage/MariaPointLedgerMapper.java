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
import org.jetbrains.annotations.Nullable;

public interface MariaPointLedgerMapper extends PointLedgerMapper {

    @Override
    @Insert("""
            INSERT INTO PointLedger (staffUuid, delta, kind, ticketId, rewardId, actorUuid, note, createdTime)
            VALUES (#{staffUuid}, #{delta}, #{kind}, #{ticketId}, #{rewardId}, #{actorUuid}, #{note}, #{createdTime})
            """)
    void insert(@Param("staffUuid") @NotNull UUID staffUuid, @Param("delta") long delta,
                @Param("kind") @NotNull String kind, @Param("ticketId") @Nullable Long ticketId,
                @Param("rewardId") @Nullable String rewardId, @Param("actorUuid") @Nullable UUID actorUuid,
                @Param("note") @Nullable String note, @Param("createdTime") @NotNull Instant createdTime);

    @Override
    @Select("""
            SELECT id, staffUuid, delta, kind, ticketId, rewardId, actorUuid, note, createdTime
            FROM PointLedger
            WHERE staffUuid = #{staffUuid}
            ORDER BY createdTime DESC, id DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "delta", javaType = long.class),
            @Arg(column = "kind", javaType = String.class),
            @Arg(column = "ticketId", javaType = Long.class),
            @Arg(column = "rewardId", javaType = String.class),
            @Arg(column = "actorUuid", javaType = UUID.class),
            @Arg(column = "note", javaType = String.class),
            @Arg(column = "createdTime", javaType = Instant.class)
    })
    @NotNull List<PointLedgerEntity> selectByStaff(@Param("staffUuid") @NotNull UUID staffUuid,
                                                   @Param("offset") int offset, @Param("limit") int limit);

    @Override
    @Select("""
            SELECT id, staffUuid, delta, kind, ticketId, rewardId, actorUuid, note, createdTime
            FROM PointLedger
            WHERE kind = 'PURCHASE'
            ORDER BY createdTime DESC, id DESC
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "delta", javaType = long.class),
            @Arg(column = "kind", javaType = String.class),
            @Arg(column = "ticketId", javaType = Long.class),
            @Arg(column = "rewardId", javaType = String.class),
            @Arg(column = "actorUuid", javaType = UUID.class),
            @Arg(column = "note", javaType = String.class),
            @Arg(column = "createdTime", javaType = Instant.class)
    })
    @NotNull List<PointLedgerEntity> selectPurchases(@Param("offset") int offset, @Param("limit") int limit);
}
