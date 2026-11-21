package com.minecraftcitiesnetwork.tickers.placeholders;

import com.minecraftcitiesnetwork.tickers.api.LeaderboardEntry;
import com.minecraftcitiesnetwork.tickers.api.QueueCounts;
import com.minecraftcitiesnetwork.tickers.api.StaffNumbers;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.jetbrains.annotations.NotNull;

/**
 * The numbers behind the placeholders. Placeholders are asked for on the main thread, many times
 * a second, so they are answered from here and never from the database. Something else refreshes
 * these numbers in the background. Safe from any thread.
 */
public final class PlaceholderCache {

    private static final String TOP = "top_";

    private volatile QueueCounts counts = new QueueCounts(0, 0, 0, 0);
    private volatile List<LeaderboardEntry> top = List.of();
    private final Map<UUID, StaffNumbers> staff = new ConcurrentHashMap<>();

    public void counts(@NotNull QueueCounts fresh) {
        this.counts = fresh;
    }

    public void top(@NotNull List<LeaderboardEntry> fresh) {
        this.top = List.copyOf(fresh);
    }

    public void staff(@NotNull UUID player, @NotNull StaffNumbers fresh) {
        this.staff.put(player, fresh);
    }

    /** Forgets everyone but these players, so players who left do not pile up. */
    public void keepOnly(@NotNull Set<UUID> players) {
        this.staff.keySet().retainAll(players);
    }

    /**
     * The value of one placeholder, without its {@code tickers_} prefix.
     *
     * @param viewer the player it is shown to; empty when there is none
     * @return empty when there is no such placeholder. A known placeholder with nothing to show
     *     gives an empty string, never an error.
     */
    public @NotNull Optional<String> lookup(@NotNull Optional<UUID> viewer, @NotNull String name) {
        QueueCounts current = this.counts;
        Optional<StaffNumbers> own = viewer.map(this.staff::get);
        return switch (name) {
            case "waiting" -> Optional.of(String.valueOf(current.waiting()));
            case "in_progress" -> Optional.of(String.valueOf(current.inProgress()));
            case "finished_today" -> Optional.of(String.valueOf(current.finishedToday()));
            case "finished_total" -> Optional.of(String.valueOf(current.finishedTotal()));
            case "my_resolved" -> Optional.of(own.map(numbers -> String.valueOf(numbers.resolved())).orElse("0"));
            case "my_rejected" -> Optional.of(own.map(numbers -> String.valueOf(numbers.rejected())).orElse("0"));
            case "my_total" -> Optional.of(own.map(numbers -> String.valueOf(numbers.total())).orElse("0"));
            // Empty while the shop is off: there are no points to show.
            case "my_points" -> Optional.of(own.filter(numbers -> numbers.points().isPresent())
                    .map(numbers -> String.valueOf(numbers.points().getAsLong())).orElse(""));
            default -> name.startsWith(TOP) ? top(name.substring(TOP.length())) : Optional.empty();
        };
    }

    /** {@code <n>_name} or {@code <n>_total}, where n is a place on the leaderboard starting at 1. */
    private @NotNull Optional<String> top(@NotNull String rest) {
        int split = rest.indexOf('_');
        if (split < 1) {
            return Optional.empty();
        }
        int rank;
        try {
            rank = Integer.parseInt(rest.substring(0, split));
        } catch (NumberFormatException ex) {
            return Optional.empty();
        }
        String field = rest.substring(split + 1);
        if (!field.equals("name") && !field.equals("total")) {
            return Optional.empty();
        }
        List<LeaderboardEntry> current = this.top;
        if (rank < 1 || rank > current.size()) {
            // Nobody holds that place yet.
            return Optional.of("");
        }
        LeaderboardEntry entry = current.get(rank - 1);
        return Optional.of(field.equals("name") ? entry.name() : String.valueOf(entry.total()));
    }
}
