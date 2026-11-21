package com.minecraftcitiesnetwork.tickers.stats;

import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.storage.StatsStore;
import java.time.Clock;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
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
 * Staff stats, the leaderboard and the history of finished tickets. A returned future fails only
 * for a broken database or similar; the cause is already logged.
 */
public final class StatsService {

    private final StatsStore store;
    private final AtomicReference<TicketSettings> settings;
    private final Clock clock;
    private final Executor dbExecutor;
    private final Logger logger;

    public StatsService(@NotNull StatsStore store, @NotNull AtomicReference<TicketSettings> settings,
                        @NotNull Clock clock, @NotNull Executor dbExecutor, @NotNull Logger logger) {
        this.store = store;
        this.settings = settings;
        this.clock = clock;
        this.dbExecutor = dbExecutor;
        this.logger = logger;
    }

    public @NotNull CompletableFuture<StaffStats> staffStats(@NotNull UUID staff) {
        return async("read staff stats", () -> this.store.staffStats(staff));
    }

    public @NotNull CompletableFuture<List<StaffStats>> leaderboard(int count) {
        return async("read the leaderboard", () -> this.store.leaderboard(Math.max(1, count)));
    }

    /** One page of finished tickets, newest first. A page past the end gives the last page. */
    public @NotNull CompletableFuture<HistoryPage> history(int page) {
        return async("read the ticket history", () -> {
            int pageSize = this.settings.get().queuePageSize();
            int pages = Math.max(1, (this.store.finishedCount() + pageSize - 1) / pageSize);
            int shown = Math.clamp(page, 1, pages);
            return new HistoryPage(this.store.history((shown - 1) * pageSize, pageSize), shown, pages);
        });
    }

    /** One finished ticket; empty when the ticket does not exist or is still open. */
    public @NotNull CompletableFuture<Optional<HistoryEntry>> entry(long ticketId) {
        return async("read a finished ticket", () -> this.store.entry(ticketId));
    }

    /** @param by who reset the stats; empty for the console */
    public @NotNull CompletableFuture<Void> reset(@NotNull UUID staff, @NotNull Optional<UUID> by) {
        return async("reset staff stats", () -> {
            this.store.reset(staff, by.orElse(null), this.clock.instant().truncatedTo(ChronoUnit.SECONDS));
            return null;
        });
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
