package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaCooldownMapper extends CooldownMapper {

    @Override
    @Select("""
            SELECT expiresTime
            FROM Cooldown
            WHERE playerUuid = #{playerUuid}
            AND kind = #{kind}
            """)
    @NotNull Optional<Instant> selectExpiry(@Param("playerUuid") @NotNull UUID playerUuid,
                                            @Param("kind") @NotNull String kind);

    @Override
    @Insert("""
            INSERT INTO Cooldown (playerUuid, kind, expiresTime)
            VALUES (#{playerUuid}, #{kind}, #{expiresTime})
            ON DUPLICATE KEY UPDATE expiresTime = VALUES(expiresTime)
            """)
    void upsert(@Param("playerUuid") @NotNull UUID playerUuid, @Param("kind") @NotNull String kind,
                @Param("expiresTime") @NotNull Instant expiresTime);
}
