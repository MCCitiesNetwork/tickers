package com.minecraftcitiesnetwork.tickers.duty;

import com.minecraftcitiesnetwork.tickers.network.DutyMessage;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DutyCacheTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
    private static final Instant LATER = NOW.plusSeconds(3600);

    private final DutyCache cache = new DutyCache(Clock.fixed(NOW, ZoneOffset.UTC));
    private final UUID staff = UUID.randomUUID();
    private int readsDone;

    private static @NotNull DutyMessage wentOff(@NotNull UUID staff) {
        return new DutyMessage("survival", staff, Optional.of(LATER), DutyMessage.Cause.SELF);
    }

    private static @NotNull DutyMessage cameBack(@NotNull UUID staff) {
        return new DutyMessage("survival", staff, Optional.empty(), DutyMessage.Cause.SELF);
    }

    /** Reads that answer in turn, as the database would when its contents change between them. */
    @SafeVarargs
    private @NotNull Supplier<Map<UUID, Instant>> reads(@NotNull Supplier<Map<UUID, Instant>>... inTurn) {
        return () -> inTurn[Math.min(this.readsDone++, inTurn.length - 1)].get();
    }

    @Test
    void loadingReplacesTheWholeCopy() {
        UUID noLongerOff = UUID.randomUUID();
        this.cache.apply(wentOff(noLongerOff));

        this.cache.load(() -> Map.of(this.staff, LATER));

        Assertions.assertFalse(this.cache.isOnDuty(this.staff));
        Assertions.assertTrue(this.cache.isOnDuty(noLongerOff));
    }

    @Test
    void aChangeThatArrivesWhileTheDatabaseIsBeingReadMakesItReadAgain() {
        this.cache.load(reads(() -> {
            // The table was read just before they went off; their message arrives before the copy is swapped.
            this.cache.apply(wentOff(this.staff));
            return Map.of();
        }, () -> Map.of(this.staff, LATER)));

        Assertions.assertEquals(2, this.readsDone);
        Assertions.assertFalse(this.cache.isOnDuty(this.staff));
    }

    @Test
    void aMessageThatArrivesOutOfOrderIsPutRightByTheReadThatFollowsIt() {
        // They went off and came back, in that order, but the "went off" message is the one that arrives last.
        this.cache.load(reads(() -> {
            this.cache.apply(wentOff(this.staff));
            return Map.of();
        }, Map::of));

        Assertions.assertTrue(this.cache.isOnDuty(this.staff));
    }

    @Test
    void whileLoadingTheOldCopyIsStillWholeNotEmptied() {
        this.cache.apply(wentOff(this.staff));
        boolean[] onDutyMeanwhile = new boolean[1];

        this.cache.load(() -> {
            onDutyMeanwhile[0] = this.cache.isOnDuty(this.staff);
            return Map.of(this.staff, LATER);
        });

        Assertions.assertFalse(onDutyMeanwhile[0]);
    }

    @Test
    void whenChangesKeepArrivingItTakesTheLastReadWithTheChangesThatArrivedDuringItOnTop() {
        UUID other = UUID.randomUUID();

        this.cache.load(() -> {
            this.readsDone++;
            this.cache.apply(wentOff(this.staff));
            // Out of date every time: it never has the change that has just arrived.
            return Map.of(other, LATER);
        });

        Assertions.assertEquals(DutyCache.MAX_READS, this.readsDone);
        Assertions.assertFalse(this.cache.isOnDuty(this.staff));
        // What the database held is not thrown away: at startup the copy would otherwise stay empty.
        Assertions.assertFalse(this.cache.isOnDuty(other));
    }

    @Test
    void aLoadThatFailsLeavesTheCopyAsItWas() {
        this.cache.apply(wentOff(this.staff));
        IllegalStateException broken = new IllegalStateException("database down");

        Assertions.assertSame(broken, Assertions.assertThrows(IllegalStateException.class, () -> this.cache.load(() -> {
            throw broken;
        })));

        Assertions.assertFalse(this.cache.isOnDuty(this.staff));
    }

    @Test
    void timeOffThatHasRunOutCountsAsOnDuty() {
        this.cache.load(() -> Map.of(this.staff, NOW));

        Assertions.assertTrue(this.cache.isOnDuty(this.staff));
    }
}
