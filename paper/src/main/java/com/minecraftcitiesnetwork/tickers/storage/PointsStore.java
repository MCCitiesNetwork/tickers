package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.shop.LedgerLine;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/**
 * Shop balances and their ledger. Every change updates the balance and adds a ledger row in one
 * transaction, and spending is a conditional update, so a balance can never go negative even
 * with purchases on two servers at once. Every method blocks.
 */
public final class PointsStore {

    private static final String PURCHASE = "PURCHASE";
    private static final String ADJUST = "ADJUST";

    private final MariaDatabase database;

    public PointsStore(@NotNull MariaDatabase database) {
        this.database = database;
    }

    public long balance(@NotNull UUID staff) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.shopBalanceMapper().selectPoints(staff).orElse(0L);
        }
    }

    /** @return the balance afterwards; empty when the balance did not cover the cost, and nothing changed */
    public @NotNull OptionalLong purchase(@NotNull UUID staff, @NotNull String rewardId, long cost,
                                          @NotNull Instant now) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            if (session.shopBalanceMapper().debit(staff, cost) == 0) {
                return OptionalLong.empty();
            }
            session.pointLedgerMapper().insert(staff, -cost, PURCHASE, null, rewardId, null, null, now);
            session.session().commit();
            return OptionalLong.of(session.shopBalanceMapper().selectPoints(staff).orElse(0L));
        }
    }

    /**
     * Adds points, or removes them when {@code delta} is negative.
     *
     * @param by who made the change; null for the console
     * @return the balance afterwards; empty when removing would take it below zero, and nothing changed
     */
    public @NotNull OptionalLong adjust(@NotNull UUID staff, long delta, @Nullable UUID by, @NotNull String note,
                                        @NotNull Instant now) {
        try (SqlSessionWrapper session = this.database.openSession()) {
            if (delta >= 0) {
                session.shopBalanceMapper().add(staff, delta);
            } else if (session.shopBalanceMapper().debit(staff, -delta) == 0) {
                return OptionalLong.empty();
            }
            session.pointLedgerMapper().insert(staff, delta, ADJUST, null, null, by, note, now);
            session.session().commit();
            return OptionalLong.of(session.shopBalanceMapper().selectPoints(staff).orElse(0L));
        }
    }

    /** One staff member's ledger, newest first. */
    public @NotNull List<LedgerLine> log(@NotNull UUID staff, int offset, int limit) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.pointLedgerMapper().selectByStaff(staff, offset, limit).stream()
                    .map(PointsStore::toLine).toList();
        }
    }

    /** Every purchase, newest first. */
    public @NotNull List<LedgerLine> purchases(int offset, int limit) {
        try (SqlSessionWrapper session = this.database.openSession(true)) {
            return session.pointLedgerMapper().selectPurchases(offset, limit).stream()
                    .map(PointsStore::toLine).toList();
        }
    }

    private static @NotNull LedgerLine toLine(@NotNull PointLedgerEntity entity) {
        return new LedgerLine(entity.staffUuid(), entity.delta(), LedgerLine.Kind.valueOf(entity.kind()),
                Optional.ofNullable(entity.ticketId()), Optional.ofNullable(entity.rewardId()),
                Optional.ofNullable(entity.actorUuid()), Optional.ofNullable(entity.note()), entity.createdTime());
    }
}
