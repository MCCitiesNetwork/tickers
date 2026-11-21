package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaChatReturnMapper extends ChatReturnMapper {

    @Override
    @Insert("""
            INSERT IGNORE INTO ChatReturn (playerUuid, previousChannel)
            VALUES (#{playerUuid}, #{previousChannel})
            """)
    int insertIfAbsent(@Param("playerUuid") @NotNull UUID playerUuid,
                       @Param("previousChannel") @NotNull String previousChannel);

    @Override
    @Select("""
            SELECT previousChannel
            FROM ChatReturn
            WHERE playerUuid = #{playerUuid}
            """)
    @NotNull Optional<String> select(@Param("playerUuid") @NotNull UUID playerUuid);

    @Override
    @Delete("""
            DELETE FROM ChatReturn
            WHERE playerUuid = #{playerUuid}
            """)
    int delete(@Param("playerUuid") @NotNull UUID playerUuid);
}
