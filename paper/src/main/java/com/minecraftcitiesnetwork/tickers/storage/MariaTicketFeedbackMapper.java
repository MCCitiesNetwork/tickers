package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Collection;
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

public interface MariaTicketFeedbackMapper extends TicketFeedbackMapper {

    @Override
    @Insert("""
            INSERT INTO TicketFeedback (ticketId, closedTime, closedByUuid)
            VALUES (#{ticketId}, #{closedTime}, #{closedByUuid})
            """)
    void insert(@Param("ticketId") long ticketId, @Param("closedTime") @NotNull Instant closedTime,
                @Param("closedByUuid") @NotNull UUID closedByUuid);

    @Override
    @Select("""
            <script>
            SELECT t.id AS ticketId, t.ownerUuid
            FROM Ticket t
            JOIN TicketFeedback f ON f.ticketId = t.id
            WHERE t.stage = 'AWAITING_FEEDBACK'
            AND (f.lastPromptTime IS NULL OR f.lastPromptTime &lt; #{promptedBefore})
            AND t.ownerUuid IN
            <foreach item="owner" collection="owners" open="(" separator="," close=")">#{owner}</foreach>
            ORDER BY t.id
            </script>
            """)
    @ConstructorArgs({
            @Arg(column = "ticketId", javaType = long.class),
            @Arg(column = "ownerUuid", javaType = UUID.class)
    })
    @NotNull List<DuePromptEntity> selectDue(@Param("owners") @NotNull Collection<UUID> owners,
                                             @Param("promptedBefore") @NotNull Instant promptedBefore);

    @Override
    @Update("""
            UPDATE TicketFeedback
            SET lastPromptTime = #{when}
            WHERE ticketId = #{ticketId}
            """)
    int touchPrompt(@Param("ticketId") long ticketId, @Param("when") @NotNull Instant when);

    @Override
    @Select("""
            SELECT id
            FROM Ticket
            WHERE ownerUuid = #{ownerUuid}
            AND stage = 'AWAITING_FEEDBACK'
            ORDER BY openedTime, id
            LIMIT 1
            """)
    @NotNull Optional<Long> selectAwaitingOf(@Param("ownerUuid") @NotNull UUID ownerUuid);
}
