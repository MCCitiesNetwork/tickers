package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface MariaTicketMapper extends TicketMapper {

    @Override
    @Insert("""
            INSERT INTO Ticket (type, category, ownerUuid, description, originServer, openedTime, limitKey, stage)
            VALUES (#{ticket.type}, #{ticket.category}, #{ticket.ownerUuid}, #{ticket.description},
                    #{ticket.originServer}, #{ticket.openedTime}, #{ticket.limitKey}, #{ticket.stage})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "holder.id", keyColumn = "id")
    void insert(@Param("ticket") @NotNull TicketEntity ticket, @Param("holder") @NotNull IdHolder holder);

    @Override
    @Select("""
            SELECT id, type, category, ownerUuid, description, originServer, openedTime, limitKey, stage
            FROM Ticket
            WHERE id = #{id}
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "type", javaType = String.class),
            @Arg(column = "category", javaType = String.class),
            @Arg(column = "ownerUuid", javaType = UUID.class),
            @Arg(column = "description", javaType = String.class),
            @Arg(column = "originServer", javaType = String.class),
            @Arg(column = "openedTime", javaType = Instant.class),
            @Arg(column = "limitKey", javaType = String.class),
            @Arg(column = "stage", javaType = String.class)
    })
    @NotNull Optional<TicketEntity> selectById(@Param("id") long id);

    @Override
    @Select("""
            SELECT stage
            FROM Ticket
            WHERE id = #{id}
            FOR UPDATE
            """)
    @NotNull Optional<String> lockStage(@Param("id") long id);

    @Override
    @Update("""
            <script>
            UPDATE Ticket
            SET stage = #{newStage}
            WHERE id = #{id}
            AND stage IN
            <foreach item="stage" collection="expectedStages" open="(" separator="," close=")">#{stage}</foreach>
            </script>
            """)
    int updateStage(@Param("id") long id, @Param("expectedStages") @NotNull List<String> expectedStages,
                    @Param("newStage") @NotNull String newStage);

    @Override
    @Update("""
            UPDATE Ticket
            SET stage = 'IN_PROGRESS'
            WHERE id = #{id}
            AND stage = 'WAITING'
            AND ownerUuid <> #{staffUuid}
            """)
    int claim(@Param("id") long id, @Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Select("""
            <script>
            SELECT id, type, category, ownerUuid, description, originServer, openedTime, limitKey, stage
            FROM Ticket
            WHERE stage IN
            <foreach item="stage" collection="stages" open="(" separator="," close=")">#{stage}</foreach>
            <if test="category != null">AND category = #{category}</if>
            <if test="type != null">AND type = #{type}</if>
            ORDER BY openedTime, id
            LIMIT #{limit} OFFSET #{offset}
            </script>
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "type", javaType = String.class),
            @Arg(column = "category", javaType = String.class),
            @Arg(column = "ownerUuid", javaType = UUID.class),
            @Arg(column = "description", javaType = String.class),
            @Arg(column = "originServer", javaType = String.class),
            @Arg(column = "openedTime", javaType = Instant.class),
            @Arg(column = "limitKey", javaType = String.class),
            @Arg(column = "stage", javaType = String.class)
    })
    @NotNull List<TicketEntity> selectQueue(@Param("stages") @NotNull List<String> stages,
                                            @Param("category") @Nullable String category,
                                            @Param("type") @Nullable String type,
                                            @Param("offset") int offset, @Param("limit") int limit);

    @Override
    @Select("""
            <script>
            SELECT COUNT(*)
            FROM Ticket
            WHERE stage IN
            <foreach item="stage" collection="stages" open="(" separator="," close=")">#{stage}</foreach>
            <if test="category != null">AND category = #{category}</if>
            <if test="type != null">AND type = #{type}</if>
            </script>
            """)
    int countQueue(@Param("stages") @NotNull List<String> stages, @Param("category") @Nullable String category,
                   @Param("type") @Nullable String type);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM Ticket
            WHERE stage = #{stage}
            """)
    int countByStage(@Param("stage") @NotNull String stage);

    @Override
    @Select("""
            SELECT COUNT(*) + 1
            FROM Ticket ahead
            JOIN Ticket target ON target.id = #{id}
            WHERE ahead.stage IN ('WAITING', 'SUSPENDED')
            AND (ahead.openedTime < target.openedTime
                 OR (ahead.openedTime = target.openedTime AND ahead.id < target.id))
            """)
    int positionOf(@Param("id") long id);

    @Override
    @Select("""
            SELECT id, type, category, ownerUuid, description, originServer, openedTime, limitKey, stage
            FROM Ticket
            WHERE ownerUuid = #{ownerUuid}
            AND type = #{type}
            AND stage <> 'FINISHED'
            ORDER BY openedTime, id
            LIMIT 1
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "type", javaType = String.class),
            @Arg(column = "category", javaType = String.class),
            @Arg(column = "ownerUuid", javaType = UUID.class),
            @Arg(column = "description", javaType = String.class),
            @Arg(column = "originServer", javaType = String.class),
            @Arg(column = "openedTime", javaType = Instant.class),
            @Arg(column = "limitKey", javaType = String.class),
            @Arg(column = "stage", javaType = String.class)
    })
    @NotNull Optional<TicketEntity> selectOpenByOwnerAndType(@Param("ownerUuid") @NotNull UUID ownerUuid,
                                                             @Param("type") @NotNull String type);

    @Override
    @Select("""
            SELECT id, type, category, ownerUuid, description, originServer, openedTime, limitKey, stage
            FROM Ticket
            WHERE ownerUuid = #{ownerUuid}
            AND stage <> 'FINISHED'
            ORDER BY openedTime, id
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "type", javaType = String.class),
            @Arg(column = "category", javaType = String.class),
            @Arg(column = "ownerUuid", javaType = UUID.class),
            @Arg(column = "description", javaType = String.class),
            @Arg(column = "originServer", javaType = String.class),
            @Arg(column = "openedTime", javaType = Instant.class),
            @Arg(column = "limitKey", javaType = String.class),
            @Arg(column = "stage", javaType = String.class)
    })
    @NotNull List<TicketEntity> selectOpenByOwner(@Param("ownerUuid") @NotNull UUID ownerUuid);

    @Override
    @Select("""
            SELECT id, type, category, ownerUuid, description, originServer, openedTime, limitKey, stage
            FROM Ticket
            WHERE activeLimitKey = #{limitKey}
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "type", javaType = String.class),
            @Arg(column = "category", javaType = String.class),
            @Arg(column = "ownerUuid", javaType = UUID.class),
            @Arg(column = "description", javaType = String.class),
            @Arg(column = "originServer", javaType = String.class),
            @Arg(column = "openedTime", javaType = Instant.class),
            @Arg(column = "limitKey", javaType = String.class),
            @Arg(column = "stage", javaType = String.class)
    })
    @NotNull Optional<TicketEntity> selectOpenByLimitKey(@Param("limitKey") @NotNull String limitKey);
}
