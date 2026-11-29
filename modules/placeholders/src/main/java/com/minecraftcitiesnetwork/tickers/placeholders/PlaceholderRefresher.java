package com.minecraftcitiesnetwork.tickers.placeholders;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import org.jetbrains.annotations.NotNull;

/**
 * Brings the cached numbers up to date, one refresh at a time.
 *
 * <p>A refresh that comes due while the last one's numbers are still out is skipped. Results are
 * written as they arrive, so two refreshes out at once could finish in either order and leave the
 * older numbers showing, or put back a staff member the newer one had just forgotten. And with the
 * database slow, every refresh would queue more queries behind the last.
 */
public final class PlaceholderRefresher {

    private final PlaceholderNumbers numbers;
    private final PlaceholderCache cache;
    private final Duration giveUpAfter;
    private final AtomicBoolean out = new AtomicBoolean();
    /** The number of the refresh that last went out. */
    private final AtomicLong latest = new AtomicLong();

    /** @param giveUpAfter how long to wait for numbers before letting the next refresh out without them */
    public PlaceholderRefresher(@NotNull PlaceholderNumbers numbers, @NotNull PlaceholderCache cache,
                                @NotNull Duration giveUpAfter) {
        this.numbers = numbers;
        this.cache = cache;
        this.giveUpAfter = giveUpAfter;
    }

    /**
     * @param staff   the staff on this server, who each have numbers of their own
     * @param topSize how many places of the leaderboard to read
     * @return done when this refresh's numbers are all in, at once when it was skipped, and failed
     *     when any of them failed or they were given up on
     */
    public @NotNull CompletableFuture<Void> refresh(@NotNull Set<UUID> staff, int topSize) {
        if (!this.out.compareAndSet(false, true)) {
            return CompletableFuture.completedFuture(null);
        }
        // Numbers given up on may still turn up, after a later refresh has gone out: they are
        // recognised by their number and ignored.
        long mine = this.latest.incrementAndGet();
        this.cache.keepOnly(staff);
        // A failure is already logged by the plugin; the placeholders keep their last numbers.
        List<CompletableFuture<Void>> asked = new ArrayList<>();
        asked.add(this.numbers.queueCounts().thenAccept(fresh -> ifLatest(mine, () -> this.cache.counts(fresh))));
        asked.add(this.numbers.leaderboard(topSize).thenAccept(fresh -> ifLatest(mine, () -> this.cache.top(fresh))));
        staff.forEach(player -> asked.add(this.numbers.staffNumbers(player)
                .thenAccept(fresh -> ifLatest(mine, () -> this.cache.staff(player, fresh)))));
        return CompletableFuture.allOf(asked.toArray(CompletableFuture[]::new))
                .orTimeout(this.giveUpAfter.toMillis(), TimeUnit.MILLISECONDS)
                .whenComplete((done, thrown) -> this.out.set(false));
    }

    private void ifLatest(long refresh, @NotNull Runnable write) {
        if (this.latest.get() == refresh) {
            write.run();
        }
    }
}
