package com.minecraftcitiesnetwork.tickers.placeholders;

import com.minecraftcitiesnetwork.tickers.api.LeaderboardEntry;
import com.minecraftcitiesnetwork.tickers.api.QueueCounts;
import com.minecraftcitiesnetwork.tickers.api.StaffNumbers;
import com.minecraftcitiesnetwork.tickers.api.TicketsApi;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.jetbrains.annotations.NotNull;

/** The numbers the placeholders show, read from the plugin. Each read is a database query. */
public interface PlaceholderNumbers {

    @NotNull CompletableFuture<QueueCounts> queueCounts();

    @NotNull CompletableFuture<List<LeaderboardEntry>> leaderboard(int count);

    @NotNull CompletableFuture<StaffNumbers> staffNumbers(@NotNull UUID staff);

    static @NotNull PlaceholderNumbers of(@NotNull TicketsApi api) {
        return new PlaceholderNumbers() {
            @Override
            public @NotNull CompletableFuture<QueueCounts> queueCounts() {
                return api.queueCounts();
            }

            @Override
            public @NotNull CompletableFuture<List<LeaderboardEntry>> leaderboard(int count) {
                return api.leaderboard(count);
            }

            @Override
            public @NotNull CompletableFuture<StaffNumbers> staffNumbers(@NotNull UUID staff) {
                return api.staffNumbers(staff);
            }
        };
    }
}
