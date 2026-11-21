package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaMentorshipMapper extends MentorshipMapper {

    @Override
    @Insert("""
            INSERT IGNORE INTO Mentorship (mentorUuid, menteeUuid, createdByUuid, createdTime)
            VALUES (#{mentorUuid}, #{menteeUuid}, #{createdByUuid}, #{createdTime})
            """)
    int insertIfAbsent(@NotNull MentorshipEntity mentorship);

    @Override
    @Delete("""
            DELETE FROM Mentorship
            WHERE mentorUuid = #{mentorUuid}
            AND menteeUuid = #{menteeUuid}
            """)
    int delete(@Param("mentorUuid") @NotNull UUID mentorUuid, @Param("menteeUuid") @NotNull UUID menteeUuid);

    @Override
    @Select("""
            SELECT COUNT(*) > 0
            FROM Mentorship
            WHERE mentorUuid = #{mentorUuid}
            AND menteeUuid = #{menteeUuid}
            """)
    boolean isMentorOf(@Param("mentorUuid") @NotNull UUID mentorUuid, @Param("menteeUuid") @NotNull UUID menteeUuid);

    @Override
    @Select("""
            SELECT mentorUuid, menteeUuid, createdByUuid, createdTime
            FROM Mentorship
            ORDER BY createdTime, mentorUuid, menteeUuid
            """)
    @ConstructorArgs({
            @Arg(column = "mentorUuid", javaType = UUID.class),
            @Arg(column = "menteeUuid", javaType = UUID.class),
            @Arg(column = "createdByUuid", javaType = UUID.class),
            @Arg(column = "createdTime", javaType = Instant.class)
    })
    @NotNull List<MentorshipEntity> selectAll();
}
