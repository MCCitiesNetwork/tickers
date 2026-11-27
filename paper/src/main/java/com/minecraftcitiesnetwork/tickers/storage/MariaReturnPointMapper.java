package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaReturnPointMapper extends ReturnPointMapper {

    @Override
    @Insert("""
            INSERT IGNORE INTO ReturnPoint (staffUuid, server, worldName, x, y, z, yaw, pitch, createdTime)
            VALUES (#{staffUuid}, #{server}, #{worldName}, #{x}, #{y}, #{z}, #{yaw}, #{pitch}, #{createdTime})
            """)
    int insertIfAbsent(@NotNull ReturnPointEntity point);

    @Override
    @Select("""
            SELECT staffUuid, server, worldName, x, y, z, yaw, pitch, createdTime
            FROM ReturnPoint
            WHERE staffUuid = #{staffUuid}
            """)
    @ConstructorArgs({
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "server", javaType = String.class),
            @Arg(column = "worldName", javaType = String.class),
            @Arg(column = "x", javaType = double.class),
            @Arg(column = "y", javaType = double.class),
            @Arg(column = "z", javaType = double.class),
            @Arg(column = "yaw", javaType = float.class),
            @Arg(column = "pitch", javaType = float.class),
            @Arg(column = "createdTime", javaType = Instant.class)
    })
    @NotNull Optional<ReturnPointEntity> select(@Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Select("""
            SELECT staffUuid, server, worldName, x, y, z, yaw, pitch, createdTime
            FROM ReturnPoint
            WHERE staffUuid = #{staffUuid}
            FOR UPDATE
            """)
    @ConstructorArgs({
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "server", javaType = String.class),
            @Arg(column = "worldName", javaType = String.class),
            @Arg(column = "x", javaType = double.class),
            @Arg(column = "y", javaType = double.class),
            @Arg(column = "z", javaType = double.class),
            @Arg(column = "yaw", javaType = float.class),
            @Arg(column = "pitch", javaType = float.class),
            @Arg(column = "createdTime", javaType = Instant.class)
    })
    @NotNull Optional<ReturnPointEntity> selectForUpdate(@Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Delete("""
            DELETE FROM ReturnPoint
            WHERE staffUuid = #{staffUuid}
            """)
    int delete(@Param("staffUuid") @NotNull UUID staffUuid);
}
