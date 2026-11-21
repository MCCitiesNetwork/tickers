package com.minecraftcitiesnetwork.tickers.ticket;

import java.time.Duration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TimesTest {

    @Test
    void aDurationIsShownInItsTwoLargestUnits() {
        Assertions.assertEquals("30m", Times.duration(Duration.ofMinutes(30)));
        Assertions.assertEquals("1h 30m", Times.duration(Duration.ofMinutes(90)));
        Assertions.assertEquals("2h", Times.duration(Duration.ofHours(2)));
        Assertions.assertEquals("2d 3h", Times.duration(Duration.ofHours(51).plusMinutes(20)));
        Assertions.assertEquals("7d", Times.duration(Duration.ofDays(7)));
    }

    @Test
    void lessThanAMinuteIsShownAsOneMinuteAndSecondsRoundUp() {
        Assertions.assertEquals("1m", Times.duration(Duration.ofSeconds(10)));
        Assertions.assertEquals("2m", Times.duration(Duration.ofSeconds(61)));
        Assertions.assertEquals("1m", Times.duration(Duration.ZERO));
    }
}
