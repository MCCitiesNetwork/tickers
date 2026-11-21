package com.minecraftcitiesnetwork.tickers.storage;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Arg;
import org.apache.ibatis.annotations.ConstructorArgs;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.jetbrains.annotations.NotNull;

public interface MariaStaffDutyMapper extends StaffDutyMapper {

    @Override
    @Insert("""
            INSERT INTO StaffDuty (staffUuid, offUntil)
            VALUES (#{staffUuid}, #{offUntil})
            ON DUPLICATE KEY UPDATE offUntil = VALUES(offUntil)
            """)
    void upsert(@Param("staffUuid") @NotNull UUID staffUuid, @Param("offUntil") @NotNull Instant offUntil);

    @Override
    @Delete("""
            DELETE FROM StaffDuty
            WHERE staffUuid = #{staffUuid}
            """)
    int delete(@Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Select("""
            SELECT offUntil
            FROM StaffDuty
            WHERE staffUuid = #{staffUuid}
            """)
    @NotNull Optional<Instant> selectOffUntil(@Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Select("""
            SELECT staffUuid, offUntil
            FROM StaffDuty
            ORDER BY offUntil, staffUuid
            """)
    @ConstructorArgs({
            @Arg(column = "staffUuid", javaType = UUID.class),
            @Arg(column = "offUntil", javaType = Instant.class)
    })
    @NotNull List<StaffDutyEntity> selectAll();

    @Override
    @Select("""
            SELECT staffUuid
            FROM StaffDuty
            WHERE offUntil <= #{now}
            ORDER BY offUntil, staffUuid
            """)
    @NotNull List<UUID> selectExpired(@Param("now") @NotNull Instant now);

    @Override
    @Delete("""
            DELETE FROM StaffDuty
            WHERE staffUuid = #{staffUuid}
            AND offUntil <= #{now}
            """)
    int deleteIfExpired(@Param("staffUuid") @NotNull UUID staffUuid, @Param("now") @NotNull Instant now);
}
