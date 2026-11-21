package com.minecraftcitiesnetwork.tickers.storage;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.Calendar;
import java.util.TimeZone;
import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;
import org.apache.ibatis.type.MappedTypes;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Stores every time in UTC, whatever zone the server runs in.
 *
 * <p>MyBatis's own handler lets the JDBC driver convert using the JVM's default zone. Servers on
 * one network may run in different zones, so two of them would then read the same stored value as
 * different moments, and disagree about when a cooldown or a grace period ends.
 */
@MappedTypes(Instant.class)
public class UtcInstantTypeHandler extends BaseTypeHandler<Instant> {

    private static final TimeZone UTC = TimeZone.getTimeZone("UTC");

    /** A Calendar is not thread-safe, so each call gets its own. */
    private static @NotNull Calendar utc() {
        return Calendar.getInstance(UTC);
    }

    private static @Nullable Instant toInstant(@Nullable Timestamp timestamp) {
        return timestamp == null ? null : timestamp.toInstant();
    }

    @Override
    public void setNonNullParameter(@NotNull PreparedStatement ps, int i, @NotNull Instant parameter,
                                    @Nullable JdbcType jdbcType) throws SQLException {
        ps.setTimestamp(i, Timestamp.from(parameter), utc());
    }

    @Override
    public @Nullable Instant getNullableResult(@NotNull ResultSet rs, @NotNull String columnName) throws SQLException {
        return toInstant(rs.getTimestamp(columnName, utc()));
    }

    @Override
    public @Nullable Instant getNullableResult(@NotNull ResultSet rs, int columnIndex) throws SQLException {
        return toInstant(rs.getTimestamp(columnIndex, utc()));
    }

    @Override
    public @Nullable Instant getNullableResult(@NotNull CallableStatement cs, int columnIndex) throws SQLException {
        return toInstant(cs.getTimestamp(columnIndex, utc()));
    }
}
