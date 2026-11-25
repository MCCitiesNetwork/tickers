package com.minecraftcitiesnetwork.tickers.placeholders;

import com.minecraftcitiesnetwork.tickers.api.LeaderboardEntry;
import com.minecraftcitiesnetwork.tickers.api.QueueCounts;
import com.minecraftcitiesnetwork.tickers.api.StaffNumbers;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeoutException;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlaceholderRefresherTest {

    /** Numbers that arrive only when the test completes them, in the order they were asked for. */
    private static final class PendingNumbers implements PlaceholderNumbers {

        private final List<CompletableFuture<QueueCounts>> counts = new ArrayList<>();
        private final List<CompletableFuture<List<LeaderboardEntry>>> tops = new ArrayList<>();
        private final List<CompletableFuture<StaffNumbers>> staff = new ArrayList<>();
        private final List<Integer> topSizes = new ArrayList<>();

        @Override
        public @NotNull CompletableFuture<QueueCounts> queueCounts() {
            CompletableFuture<QueueCounts> asked = new CompletableFuture<>();
            this.counts.add(asked);
            return asked;
        }

        @Override
        public @NotNull CompletableFuture<List<LeaderboardEntry>> leaderboard(int count) {
            CompletableFuture<List<LeaderboardEntry>> asked = new CompletableFuture<>();
            this.tops.add(asked);
            this.topSizes.add(count);
            return asked;
        }

        @Override
        public @NotNull CompletableFuture<StaffNumbers> staffNumbers(@NotNull UUID player) {
            CompletableFuture<StaffNumbers> asked = new CompletableFuture<>();
            this.staff.add(asked);
            return asked;
        }
    }

    private final PendingNumbers numbers = new PendingNumbers();
    private final PlaceholderCache cache = new PlaceholderCache();
    private final PlaceholderRefresher refresher = new PlaceholderRefresher(this.numbers, this.cache,
            Duration.ofMinutes(1));
    private final UUID staff = UUID.randomUUID();

    private @NotNull Optional<String> shown(@NotNull String placeholder) {
        return this.cache.lookup(Optional.of(this.staff), placeholder);
    }

    @Test
    void aRefreshFillsTheCountsTheLeaderboardAndEachStaffMembersNumbers() {
        this.refresher.refresh(Set.of(this.staff), 5);
        this.numbers.counts.getFirst().complete(new QueueCounts(3, 2, 7, 120));
        this.numbers.tops.getFirst().complete(List.of(new LeaderboardEntry(this.staff, "Steve", 9)));
        this.numbers.staff.getFirst().complete(new StaffNumbers(5, 2, OptionalLong.of(9)));

        Assertions.assertEquals(List.of(5), this.numbers.topSizes);
        Assertions.assertEquals(Optional.of("3"), shown("waiting"));
        Assertions.assertEquals(Optional.of("Steve"), shown("top_1_name"));
        Assertions.assertEquals(Optional.of("7"), shown("my_total"));
    }

    @Test
    void aRefreshThatComesDueWhileTheLastIsStillOutIsSkipped() {
        this.refresher.refresh(Set.of(this.staff), 5);
        this.refresher.refresh(Set.of(this.staff), 5);
        this.refresher.refresh(Set.of(this.staff), 5);

        // With the database slow, each skipped refresh would have queued more work behind the first.
        Assertions.assertEquals(1, this.numbers.counts.size());
        Assertions.assertEquals(1, this.numbers.staff.size());
    }

    @Test
    void soAnOlderRefreshCanNeverOverwriteANewerOne() {
        this.refresher.refresh(Set.of(this.staff), 5);
        this.refresher.refresh(Set.of(this.staff), 5);
        this.numbers.counts.getFirst().complete(new QueueCounts(1, 0, 0, 0));
        this.numbers.tops.getFirst().complete(List.of());
        this.numbers.staff.getFirst().complete(new StaffNumbers(1, 0, OptionalLong.empty()));

        // The first is back, so the next one goes out, and its numbers are the ones shown.
        this.refresher.refresh(Set.of(this.staff), 5);
        Assertions.assertEquals(2, this.numbers.counts.size());
        this.numbers.counts.get(1).complete(new QueueCounts(4, 0, 0, 0));
        Assertions.assertEquals(Optional.of("4"), shown("waiting"));
    }

    @Test
    void aStaffMemberWhoLeftWhileTheirNumbersWereOutIsNotPutBack() {
        UUID leaving = UUID.randomUUID();
        this.refresher.refresh(Set.of(this.staff, leaving), 5);
        this.numbers.counts.getFirst().complete(new QueueCounts(0, 0, 0, 0));
        this.numbers.tops.getFirst().complete(List.of());
        this.numbers.staff.forEach(asked -> asked.complete(new StaffNumbers(5, 0, OptionalLong.empty())));

        // They have left by the next refresh, which forgets them and asks for the others only.
        this.refresher.refresh(Set.of(this.staff), 5);

        Assertions.assertEquals(Optional.of("0"), this.cache.lookup(Optional.of(leaving), "my_total"));
        Assertions.assertEquals(3, this.numbers.staff.size());
    }

    @Test
    void aRefreshWhoseNumbersFailStillLetsTheNextOneOut() {
        this.refresher.refresh(Set.of(this.staff), 5);
        this.numbers.counts.getFirst().completeExceptionally(new IllegalStateException("database down"));
        this.numbers.tops.getFirst().completeExceptionally(new IllegalStateException("database down"));
        this.numbers.staff.getFirst().completeExceptionally(new IllegalStateException("database down"));

        this.refresher.refresh(Set.of(this.staff), 5);

        Assertions.assertEquals(2, this.numbers.counts.size());
        // The placeholders keep their last numbers.
        Assertions.assertEquals(Optional.of("0"), shown("waiting"));
    }

    @Test
    void numbersThatNeverArriveAreGivenUpOnSoRefreshingDoesNotStopForGood() {
        PlaceholderRefresher impatient = new PlaceholderRefresher(this.numbers, this.cache, Duration.ofMillis(1));

        CompletableFuture<Void> first = impatient.refresh(Set.of(this.staff), 5);
        Assertions.assertInstanceOf(TimeoutException.class,
                Assertions.assertThrows(CompletionException.class, first::join).getCause());
        impatient.refresh(Set.of(this.staff), 5);

        Assertions.assertEquals(2, this.numbers.counts.size());
    }

    @Test
    void numbersThatArriveAfterTheyWereGivenUpOnAreIgnored() {
        PlaceholderRefresher impatient = new PlaceholderRefresher(this.numbers, this.cache, Duration.ofMillis(1));
        UUID leaving = UUID.randomUUID();
        CompletableFuture<Void> first = impatient.refresh(Set.of(leaving), 5);
        Assertions.assertThrows(CompletionException.class, first::join);

        // The next refresh is out, and the staff member has left by then.
        impatient.refresh(Set.of(), 5);
        this.numbers.counts.get(1).complete(new QueueCounts(4, 0, 0, 0));
        // Now the first refresh's numbers turn up.
        this.numbers.counts.get(0).complete(new QueueCounts(1, 0, 0, 0));
        this.numbers.staff.get(0).complete(new StaffNumbers(5, 0, OptionalLong.empty()));

        Assertions.assertEquals(Optional.of("4"), shown("waiting"));
        Assertions.assertEquals(Optional.of("0"), this.cache.lookup(Optional.of(leaving), "my_total"));
    }

    @Test
    void aSkippedRefreshIsDoneAtOnce() {
        this.refresher.refresh(Set.of(this.staff), 5);

        Assertions.assertTrue(this.refresher.refresh(Set.of(this.staff), 5).isDone());
    }
}
