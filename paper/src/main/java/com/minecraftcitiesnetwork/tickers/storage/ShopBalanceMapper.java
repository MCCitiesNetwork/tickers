package com.minecraftcitiesnetwork.tickers.storage;

import java.util.Optional;
import java.util.UUID;
import org.jetbrains.annotations.NotNull;

/** Vendor-neutral contract for the ShopBalance table. */
public interface ShopBalanceMapper {

    /** The staff member's points; empty when they have never earned any. */
    @NotNull Optional<Long> selectPoints(@NotNull UUID staffUuid);

    void add(@NotNull UUID staffUuid, long points);

    /**
     * Takes points only if the balance covers them, so a balance can never go negative.
     *
     * @return 1 when debited, 0 when the balance was too low or absent
     */
    int debit(@NotNull UUID staffUuid, long points);
}
