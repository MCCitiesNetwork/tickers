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

public interface MariaTranscriptLineMapper extends TranscriptLineMapper {

    @Override
    @Insert("""
            INSERT INTO TranscriptLine (ticketId, senderUuid, message, sentTime)
            VALUES (#{ticketId}, #{senderUuid}, #{message}, #{sentTime})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("senderUuid") @NotNull UUID senderUuid,
                @Param("message") @NotNull String message, @Param("sentTime") @NotNull Instant sentTime);

    @Override
    @Select("""
            SELECT id, ticketId, senderUuid, message, sentTime
            FROM TranscriptLine
            WHERE ticketId = #{ticketId}
            ORDER BY id
            LIMIT #{limit} OFFSET #{offset}
            """)
    @ConstructorArgs({
            @Arg(column = "id", javaType = long.class),
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "senderUuid", javaType = UUID.class),
            @Arg(column = "message", javaType = String.class),
            @Arg(column = "sentTime", javaType = Instant.class)
    })
    @NotNull List<TranscriptLineEntity> selectPage(@Param("ticketId") long ticketId, @Param("offset") int offset,
                                                   @Param("limit") int limit);

    @Override
    @Select("""
            SELECT COUNT(*)
            FROM TranscriptLine
            WHERE ticketId = #{ticketId}
            """)
    int countOf(@Param("ticketId") long ticketId);
}
