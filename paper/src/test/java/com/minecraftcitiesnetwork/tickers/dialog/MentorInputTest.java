package com.minecraftcitiesnetwork.tickers.dialog;

import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MentorInputTest {

    @Test
    void bothNamesAreTrimmed() {
        Assertions.assertEquals(Optional.of(new MentorInput("Senior", "Trainee")),
                MentorInput.parse(" Senior ", "Trainee\n"));
    }

    @Test
    void aBlankMentorIsNothing() {
        Assertions.assertEquals(Optional.empty(), MentorInput.parse("  ", "Trainee"));
    }

    @Test
    void aBlankMenteeIsNothing() {
        Assertions.assertEquals(Optional.empty(), MentorInput.parse("Senior", ""));
    }
}
