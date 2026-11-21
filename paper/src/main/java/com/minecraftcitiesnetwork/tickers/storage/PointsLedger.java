package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import java.time.Instant;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.jetbrains.annotations.NotNull;

/**
 * Pays out shop points inside the transaction that earned them, so a balance and its ledger can
 * never disagree with the tickets behind them.
 */
final class PointsLedger {

    static final String EARN_RESOLVE = "EARN_RESOLVE";
    static final String EARN_REJECT = "EARN_REJECT";

    private final AtomicReference<ShopSettings> shop;

    PointsLedger(@NotNull AtomicReference<ShopSettings> shop) {
        this.shop = shop;
    }

    /** The points a resolved ticket earns each credited staff member; 0 while the shop is off. */
    long pointsForResolving() {
        ShopSettings settings = this.shop.get();
        return settings.enabled() ? settings.pointsResolve() : 0;
    }

    /** The points rejecting a ticket earns; 0 while the shop is off. */
    long pointsForRejecting() {
        ShopSettings settings = this.shop.get();
        return settings.enabled() ? settings.pointsReject() : 0;
    }

    /**
     * Adds points to each staff member's balance, with a ledger row each, in the caller's
     * transaction.
     *
     * @return each staff member's balance afterwards; empty when there is nothing to pay
     */
    @NotNull Map<UUID, Long> earn(@NotNull SqlSessionWrapper session, @NotNull Collection<UUID> staff,
                                  @NotNull String kind, long points, long ticketId, @NotNull Instant now) {
        if (points <= 0) {
            return Map.of();
        }
        Map<UUID, Long> balances = new LinkedHashMap<>();
        for (UUID member : staff) {
            session.shopBalanceMapper().add(member, points);
            session.pointLedgerMapper().insert(member, points, kind, ticketId, null, null, null, now);
            balances.put(member, session.shopBalanceMapper().selectPoints(member).orElse(points));
        }
        return balances;
    }
}
