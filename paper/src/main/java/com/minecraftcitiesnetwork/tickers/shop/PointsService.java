package com.minecraftcitiesnetwork.tickers.shop;

import com.minecraftcitiesnetwork.tickers.config.ShopReward;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.storage.PointsStore;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jetbrains.annotations.NotNull;

/**
 * Shop points: balances, purchases, adjustments and the ledger. Points are a separate balance,
 * so nothing here touches staff stats. A returned future fails only for a broken database or
 * similar; the cause is already logged.
 */
public final class PointsService {

    private static final int LOG_PAGE_SIZE = 10;

    private final PointsStore store;
    private final AtomicReference<ShopSettings> shop;
    private final Clock clock;
    private final Executor dbExecutor;
    private final Logger logger;

    public PointsService(@NotNull PointsStore store, @NotNull AtomicReference<ShopSettings> shop,
                         @NotNull Clock clock, @NotNull Executor dbExecutor, @NotNull Logger logger) {
        this.store = store;
        this.shop = shop;
        this.clock = clock;
        this.dbExecutor = dbExecutor;
        this.logger = logger;
    }

    public @NotNull CompletableFuture<Long> balance(@NotNull UUID staff) {
        return async("read a points balance", () -> this.store.balance(staff));
    }

    /**
     * Takes the reward's cost from the staff member's balance. On {@link PurchaseResult.Bought}
     * the caller runs the reward's commands on the main thread.
     */
    public @NotNull CompletableFuture<PurchaseResult> purchase(@NotNull UUID staff, @NotNull String rewardId) {
        return async("buy a reward", () -> {
            ShopSettings settings = this.shop.get();
            if (!settings.enabled()) {
                return new PurchaseResult.ShopClosed();
            }
            Optional<ShopReward> reward = settings.reward(rewardId);
            if (reward.isEmpty()) {
                return new PurchaseResult.NoSuchReward(rewardId);
            }
            long cost = reward.get().cost();
            OptionalLong after = this.store.purchase(staff, rewardId, cost, now());
            if (after.isEmpty()) {
                return new PurchaseResult.NotEnough(Math.max(1, cost - this.store.balance(staff)));
            }
            return new PurchaseResult.Bought(reward.get(), after.getAsLong());
        });
    }

    /**
     * Adds points, or removes them when {@code delta} is negative.
     *
     * @param by   who made the change; empty for the console
     * @param note why, kept in the ledger
     */
    public @NotNull CompletableFuture<AdjustResult> adjust(@NotNull UUID staff, long delta, @NotNull Optional<UUID> by,
                                                           @NotNull String note) {
        return async("adjust a points balance", () -> {
            OptionalLong after = this.store.adjust(staff, delta, by.orElse(null), note, now());
            if (after.isEmpty()) {
                return new AdjustResult.WouldGoNegative(this.store.balance(staff));
            }
            return new AdjustResult.Adjusted(after.getAsLong());
        });
    }

    /** One page of a staff member's ledger, newest first. Pages are 1-based. */
    public @NotNull CompletableFuture<List<LedgerLine>> log(@NotNull UUID staff, int page) {
        return async("read a points log",
                () -> this.store.log(staff, (Math.max(1, page) - 1) * LOG_PAGE_SIZE, LOG_PAGE_SIZE));
    }

    /** One page of every purchase, newest first. Pages are 1-based. */
    public @NotNull CompletableFuture<List<LedgerLine>> purchases(int page) {
        return async("read the purchase log",
                () -> this.store.purchases((Math.max(1, page) - 1) * LOG_PAGE_SIZE, LOG_PAGE_SIZE));
    }

    private @NotNull Instant now() {
        return this.clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private <T> @NotNull CompletableFuture<T> async(@NotNull String what, @NotNull Supplier<T> work) {
        return CompletableFuture.supplyAsync(work, this.dbExecutor).whenComplete((result, thrown) -> {
            if (thrown != null) {
                Throwable cause = thrown instanceof CompletionException && thrown.getCause() != null
                        ? thrown.getCause() : thrown;
                this.logger.log(Level.SEVERE, "Could not " + what + ".", cause);
            }
        });
    }
}
