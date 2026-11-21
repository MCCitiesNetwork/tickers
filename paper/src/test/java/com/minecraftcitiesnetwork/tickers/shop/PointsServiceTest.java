package com.minecraftcitiesnetwork.tickers.shop;

import com.minecraftcitiesnetwork.tickers.config.ShopReward;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.storage.AbstractDatabaseTest;
import com.minecraftcitiesnetwork.tickers.storage.PointsStore;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class PointsServiceTest extends AbstractDatabaseTest {

    private final AtomicReference<ShopSettings> shop = new AtomicReference<>(TestShops.shipped());
    private final UUID staff = UUID.randomUUID();
    private final UUID admin = UUID.randomUUID();
    private PointsService points;

    @BeforeEach
    void setUp() {
        this.points = new PointsService(new PointsStore(database), this.shop,
                Clock.fixed(Instant.parse("2026-11-21T12:00:00Z"), ZoneOffset.UTC), Runnable::run, Logger.getLogger("test"));
    }

    @Test
    void aStaffMemberWhoNeverEarnedAnythingHasNoPoints() {
        Assertions.assertEquals(0, this.points.balance(this.staff).join());
    }

    @Test
    void buyingARewardTakesItsCostAndSaysWhatIsLeft() {
        this.points.adjust(this.staff, 5, Optional.of(this.admin), "seed").join();

        PurchaseResult.Bought bought = Assertions.assertInstanceOf(PurchaseResult.Bought.class,
                this.points.purchase(this.staff, "cookie").join());

        Assertions.assertEquals("cookie", bought.reward().id());
        Assertions.assertEquals(2, bought.balanceAfter());
        Assertions.assertEquals(2, this.points.balance(this.staff).join());
    }

    @Test
    void buyingWithTooFewPointsSaysHowManyMoreAreNeededAndTakesNothing() {
        this.points.adjust(this.staff, 2, Optional.of(this.admin), "seed").join();

        PurchaseResult.NotEnough result = Assertions.assertInstanceOf(PurchaseResult.NotEnough.class,
                this.points.purchase(this.staff, "cookie").join());

        Assertions.assertEquals(1, result.needed());
        Assertions.assertEquals(2, this.points.balance(this.staff).join());
    }

    @Test
    void anUnknownRewardAndAClosedShopAreRefused() {
        Assertions.assertInstanceOf(PurchaseResult.NoSuchReward.class, this.points.purchase(this.staff, "unicorn").join());

        this.shop.set(new ShopSettings(false, 1, 1, TestShops.shipped().rewards()));
        Assertions.assertInstanceOf(PurchaseResult.ShopClosed.class, this.points.purchase(this.staff, "cookie").join());
    }

    // Repeated because the race only shows on some interleavings.
    @RepeatedTest(10)
    void concurrentPurchasesNeverOverspend() throws Exception {
        this.points.adjust(this.staff, 10, Optional.of(this.admin), "seed").join();
        ExecutorService pool = Executors.newFixedThreadPool(5);
        try {
            List<Future<PurchaseResult>> attempts = new ArrayList<>();
            for (int index = 0; index < 5; index++) {
                attempts.add(pool.submit(() -> this.points.purchase(this.staff, "cookie").join()));
            }
            int bought = 0;
            for (Future<PurchaseResult> attempt : attempts) {
                if (attempt.get() instanceof PurchaseResult.Bought) {
                    bought++;
                }
            }

            // Ten points buy three rewards at three points each, never a fourth.
            Assertions.assertEquals(3, bought);
            Assertions.assertEquals(1, this.points.balance(this.staff).join());
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void anAdjustmentBelowZeroIsRefusedAndRecordsNothing() {
        this.points.adjust(this.staff, 2, Optional.of(this.admin), "seed").join();

        AdjustResult.WouldGoNegative result = Assertions.assertInstanceOf(AdjustResult.WouldGoNegative.class,
                this.points.adjust(this.staff, -3, Optional.of(this.admin), "too much").join());

        Assertions.assertEquals(2, result.balance());
        Assertions.assertEquals(1, this.points.log(this.staff, 1).join().size());
    }

    @Test
    void everyPurchaseAndAdjustmentWritesALedgerLineNewestFirst() {
        this.points.adjust(this.staff, 5, Optional.of(this.admin), "bonus").join();
        this.points.adjust(this.staff, -1, Optional.empty(), "correction").join();
        this.points.purchase(this.staff, "cookie").join();

        List<LedgerLine> log = this.points.log(this.staff, 1).join();

        Assertions.assertEquals(List.of(LedgerLine.Kind.PURCHASE, LedgerLine.Kind.ADJUST, LedgerLine.Kind.ADJUST),
                log.stream().map(LedgerLine::kind).toList());
        Assertions.assertEquals(-3, log.get(0).delta());
        Assertions.assertEquals(Optional.of("cookie"), log.get(0).rewardId());
        Assertions.assertEquals(Optional.empty(), log.get(1).actor());
        Assertions.assertEquals(Optional.of("correction"), log.get(1).note());
        Assertions.assertEquals(Optional.of(this.admin), log.get(2).actor());
        Assertions.assertEquals(List.of("cookie"),
                this.points.purchases(1).join().stream().map(line -> line.rewardId().orElseThrow()).toList());
    }

    @Test
    void aRewardsCostComesFromTheShopAtTheMomentOfBuying() {
        this.points.adjust(this.staff, 10, Optional.of(this.admin), "seed").join();
        ShopReward pricier = new ShopReward("cookie", "Cookies", "", 7, Optional.empty(), List.of("say hi"));
        this.shop.set(new ShopSettings(true, 1, 1, List.of(pricier)));

        PurchaseResult.Bought bought = Assertions.assertInstanceOf(PurchaseResult.Bought.class,
                this.points.purchase(this.staff, "cookie").join());

        Assertions.assertEquals(3, bought.balanceAfter());
    }
}
