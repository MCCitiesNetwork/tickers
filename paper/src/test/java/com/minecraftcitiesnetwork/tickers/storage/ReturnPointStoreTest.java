package com.minecraftcitiesnetwork.tickers.storage;

import com.minecraftcitiesnetwork.tickers.player.Place;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ReturnPointStoreTest extends AbstractDatabaseTest {

    private static final Instant NOW = Instant.parse("2026-11-21T12:00:00Z");
    private static final Place OLD = new Place("survival", "world", 10.5, 64, -20.5, 90.5f, -12.25f);
    private static final Place NEWER = new Place("lobby", "world", 1, 70, 2, 0f, 0f);

    private final UUID staff = UUID.randomUUID();
    private ReturnPointStore points;

    @BeforeEach
    void setUp() {
        this.points = new ReturnPointStore(database);
    }

    @Test
    void aPlaceIsForgottenWhenItIsTheOneStillSaved() {
        this.points.saveIfAbsent(this.staff, OLD, NOW);

        Assertions.assertTrue(this.points.clearIfStill(this.staff, OLD));

        Assertions.assertEquals(Optional.empty(), this.points.find(this.staff));
    }

    @Test
    void aNewerPlaceIsNotForgottenOnBehalfOfAnOlderOne() {
        // They were sent back to the old place, never arrived, and have since been moved by a new ticket.
        this.points.saveIfAbsent(this.staff, NEWER, NOW);

        Assertions.assertFalse(this.points.clearIfStill(this.staff, OLD));

        Assertions.assertEquals(Optional.of(NEWER), this.points.find(this.staff));
    }

    @Test
    void aPlaceIsStillTheOneSavedOnlyWhileItIs() {
        Assertions.assertFalse(this.points.isStill(this.staff, OLD));
        this.points.saveIfAbsent(this.staff, OLD, NOW);

        Assertions.assertTrue(this.points.isStill(this.staff, OLD));
        Assertions.assertFalse(this.points.isStill(this.staff, NEWER));
    }

    @Test
    void forgettingAPlaceWhenNoneIsSavedDoesNothing() {
        Assertions.assertFalse(this.points.clearIfStill(this.staff, OLD));
    }
}
