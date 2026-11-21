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
import org.jetbrains.annotations.NotNull;

public interface MariaPlayerProfileMapper extends PlayerProfileMapper {

    @Override
    @Insert("""
            INSERT INTO PlayerProfile (playerUuid, name, nameLower, lastServer, lastSeenTime, isStaff, staffTier)
            VALUES (#{profile.playerUuid}, #{profile.name}, #{profile.nameLower}, #{profile.lastServer},
                    #{profile.lastSeenTime}, #{profile.isStaff}, #{profile.staffTier})
            ON DUPLICATE KEY UPDATE name = VALUES(name),
                                    nameLower = VALUES(nameLower),
                                    lastServer = VALUES(lastServer),
                                    lastSeenTime = VALUES(lastSeenTime),
                                    isStaff = VALUES(isStaff),
                                    staffTier = VALUES(staffTier)
            """)
    void upsert(@Param("profile") @NotNull PlayerProfileEntity profile);

    @Override
    @Select("""
            SELECT playerUuid, name, nameLower, lastServer, lastSeenTime, isStaff, staffTier
            FROM PlayerProfile
            WHERE nameLower = #{nameLower}
            ORDER BY lastSeenTime DESC
            LIMIT 1
            """)
    @ConstructorArgs({
            @Arg(column = "playerUuid", javaType = UUID.class),
            @Arg(column = "name", javaType = String.class),
            @Arg(column = "nameLower", javaType = String.class),
            @Arg(column = "lastServer", javaType = String.class),
            @Arg(column = "lastSeenTime", javaType = Instant.class),
            @Arg(column = "isStaff", javaType = boolean.class),
            @Arg(column = "staffTier", javaType = String.class)
    })
    @NotNull Optional<PlayerProfileEntity> selectByNameLower(@Param("nameLower") @NotNull String nameLower);

    @Override
    @Select("""
            <script>
            SELECT playerUuid, name, nameLower, lastServer, lastSeenTime, isStaff, staffTier
            FROM PlayerProfile
            WHERE playerUuid IN
            <foreach item="uuid" collection="uuids" open="(" separator="," close=")">#{uuid}</foreach>
            </script>
            """)
    @ConstructorArgs({
            @Arg(column = "playerUuid", javaType = UUID.class),
            @Arg(column = "name", javaType = String.class),
            @Arg(column = "nameLower", javaType = String.class),
            @Arg(column = "lastServer", javaType = String.class),
            @Arg(column = "lastSeenTime", javaType = Instant.class),
            @Arg(column = "isStaff", javaType = boolean.class),
            @Arg(column = "staffTier", javaType = String.class)
    })
    @NotNull List<PlayerProfileEntity> selectByUuids(@Param("uuids") @NotNull Collection<UUID> uuids);

    @Override
    @Select("""
            SELECT playerUuid, name, nameLower, lastServer, lastSeenTime, isStaff, staffTier
            FROM PlayerProfile
            WHERE isStaff = 1
            AND lastServer = #{lastServer}
            ORDER BY name
            """)
    @ConstructorArgs({
            @Arg(column = "playerUuid", javaType = UUID.class),
            @Arg(column = "name", javaType = String.class),
            @Arg(column = "nameLower", javaType = String.class),
            @Arg(column = "lastServer", javaType = String.class),
            @Arg(column = "lastSeenTime", javaType = Instant.class),
            @Arg(column = "isStaff", javaType = boolean.class),
            @Arg(column = "staffTier", javaType = String.class)
    })
    @NotNull List<PlayerProfileEntity> selectStaffByLastServer(@Param("lastServer") @NotNull String lastServer);
}
