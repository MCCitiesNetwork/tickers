package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class RejectBuilderTest {

    @Test
    void presetReasonsComeFromSettingsInOrder() {
        RejectModel model = new RejectBuilder(TestMessages.shipped()).build(12, TestSettings.defaults());

        Assertions.assertEquals(12, model.ticketId());
        Assertions.assertEquals(List.of("Not a staff matter", "Already answered in the guides", "Duplicate ticket",
                "Please use Discord for this"), model.presetReasons());
        Assertions.assertEquals(TestMessages.shipped().messageFor(MessageKeys.DIALOG_REJECT_TITLE), model.title());
    }
}
