package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import org.jetbrains.annotations.NotNull;

public interface MariaShopBalanceMapper extends ShopBalanceMapper {

    @Override
    @Select("""
            SELECT points
            FROM ShopBalance
            WHERE staffUuid = #{staffUuid}
            """)
    @NotNull Optional<Long> selectPoints(@Param("staffUuid") @NotNull UUID staffUuid);

    @Override
    @Insert("""
            INSERT INTO ShopBalance (staffUuid, points)
            VALUES (#{staffUuid}, #{points})
            ON DUPLICATE KEY UPDATE points = points + VALUES(points)
            """)
    void add(@Param("staffUuid") @NotNull UUID staffUuid, @Param("points") long points);

    @Override
    @Update("""
            UPDATE ShopBalance
            SET points = points - #{points}
            WHERE staffUuid = #{staffUuid}
            AND points >= #{points}
            """)
    int debit(@Param("staffUuid") @NotNull UUID staffUuid, @Param("points") long points);
}
