package com.minecraftcitiesnetwork.tickers.placeholders;

import com.minecraftcitiesnetwork.tickers.ModuleManifests;
import com.minecraftcitiesnetwork.tickers.api.LeaderboardEntry;
import com.minecraftcitiesnetwork.tickers.api.QueueCounts;
import com.minecraftcitiesnetwork.tickers.api.StaffNumbers;
import java.util.List;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class PlaceholderCacheTest {

    private final PlaceholderCache cache = new PlaceholderCache();
    private final UUID staff = UUID.randomUUID();

    @Test
    void countsAreShownFromTheLastNumbersReadAndStartAtZero() {
        Assertions.assertEquals(Optional.of("0"), this.cache.lookup(Optional.empty(), "waiting"));

        this.cache.counts(new QueueCounts(3, 2, 7, 120));

        Assertions.assertEquals(Optional.of("3"), this.cache.lookup(Optional.empty(), "waiting"));
        Assertions.assertEquals(Optional.of("2"), this.cache.lookup(Optional.empty(), "in_progress"));
        Assertions.assertEquals(Optional.of("7"), this.cache.lookup(Optional.empty(), "finished_today"));
        Assertions.assertEquals(Optional.of("120"), this.cache.lookup(Optional.empty(), "finished_total"));
    }

    @Test
    void aStaffMembersOwnNumbersAreTheirsAndSomeoneUnknownSeesZero() {
        this.cache.staff(this.staff, new StaffNumbers(5, 2, OptionalLong.of(9)));

        Assertions.assertEquals(Optional.of("5"), this.cache.lookup(Optional.of(this.staff), "my_resolved"));
        Assertions.assertEquals(Optional.of("2"), this.cache.lookup(Optional.of(this.staff), "my_rejected"));
        Assertions.assertEquals(Optional.of("7"), this.cache.lookup(Optional.of(this.staff), "my_total"));
        Assertions.assertEquals(Optional.of("9"), this.cache.lookup(Optional.of(this.staff), "my_points"));
        Assertions.assertEquals(Optional.of("0"), this.cache.lookup(Optional.of(UUID.randomUUID()), "my_total"));
        Assertions.assertEquals(Optional.of("0"), this.cache.lookup(Optional.empty(), "my_total"));
    }

    @Test
    void pointsAreEmptyWhenTheShopIsOff() {
        this.cache.staff(this.staff, new StaffNumbers(5, 2, OptionalLong.empty()));

        Assertions.assertEquals(Optional.of(""), this.cache.lookup(Optional.of(this.staff), "my_points"));
    }

    @Test
    void theLeaderboardIsReadByPlaceAndAPlaceNobodyHoldsIsEmpty() {
        this.cache.top(List.of(new LeaderboardEntry(this.staff, "Mod", 12),
                new LeaderboardEntry(UUID.randomUUID(), "Senior", 8)));

        Assertions.assertEquals(Optional.of("Mod"), this.cache.lookup(Optional.empty(), "top_1_name"));
        Assertions.assertEquals(Optional.of("8"), this.cache.lookup(Optional.empty(), "top_2_total"));
        Assertions.assertEquals(Optional.of(""), this.cache.lookup(Optional.empty(), "top_3_name"));
        Assertions.assertEquals(Optional.of(""), this.cache.lookup(Optional.empty(), "top_0_name"));
    }

    @Test
    void anythingElseIsNotOneOfOurs() {
        Assertions.assertEquals(Optional.empty(), this.cache.lookup(Optional.empty(), "nonsense"));
        Assertions.assertEquals(Optional.empty(), this.cache.lookup(Optional.empty(), "top_x_name"));
        Assertions.assertEquals(Optional.empty(), this.cache.lookup(Optional.empty(), "top_1_points"));
        Assertions.assertEquals(Optional.empty(), this.cache.lookup(Optional.empty(), "top_1"));
    }

    @Test
    void playersWhoLeftAreForgotten() {
        this.cache.staff(this.staff, new StaffNumbers(5, 2, OptionalLong.empty()));

        this.cache.keepOnly(Set.of());

        Assertions.assertEquals(Optional.of("0"), this.cache.lookup(Optional.of(this.staff), "my_total"));
    }

    @Test
    void theManifestUsesKebabCaseKeysAndTheHostClass() {
        ModuleManifests.assertValid(PlaceholderCacheTest.class, "placeholders", PlaceholdersModule.class, true);
    }
}
