package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.UUID;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

public interface MariaStatsResetMapper extends StatsResetMapper {

    @Override
    @Insert("""
            INSERT INTO StatsReset (staffUuid, resetTime, resetByUuid)
            VALUES (#{staffUuid}, #{resetTime}, #{resetByUuid})
            ON DUPLICATE KEY UPDATE resetTime = VALUES(resetTime),
                                    resetByUuid = VALUES(resetByUuid)
            """)
    void upsert(@Param("staffUuid") @NotNull UUID staffUuid, @Param("resetTime") @NotNull Instant resetTime,
                @Param("resetByUuid") @Nullable UUID resetByUuid);
}
