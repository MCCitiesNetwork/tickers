package com.minecraftcitiesnetwork.tickers.ticket;

import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class DescriptionRulesTest {

    private final DescriptionRules rules = new DescriptionRules(new AtomicReference<>(TestSettings.defaults()));

    @Test
    void aBlankDescriptionIsRejectedOnlyWhenRequired() {
        Assertions.assertEquals(Optional.of(MessageKeys.OPEN_DESCRIPTION_REQUIRED), this.rules.problem("   ", true));
        Assertions.assertEquals(Optional.empty(), this.rules.problem("   ", false));
    }

    @Test
    void aDescriptionAtTheLimitIsAcceptedAndOneOverIsRejected() {
        Assertions.assertEquals(Optional.empty(), this.rules.problem("a".repeat(1000), false));
        Assertions.assertEquals(Optional.of(MessageKeys.OPEN_DESCRIPTION_TOO_LONG),
                this.rules.problem("a".repeat(1001), false));
    }

    @Test
    void eightLinesAreAcceptedAndNineAreRejected() {
        Assertions.assertEquals(Optional.empty(), this.rules.problem("a\n".repeat(7) + "a", false));
        Assertions.assertEquals(Optional.of(MessageKeys.OPEN_TOO_MANY_LINES),
                this.rules.problem("a\n".repeat(8) + "a", false));
    }

    @Test
    void cleaningTrimsAndNormalisesLineEndings() {
        Assertions.assertEquals("one\ntwo", this.rules.clean("  one\r\ntwo \n"));
    }
}
