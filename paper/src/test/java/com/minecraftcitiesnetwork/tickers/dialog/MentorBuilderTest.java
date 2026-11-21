package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.collab.MentorshipEntry;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class MentorBuilderTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final MentorBuilder builder = new MentorBuilder(this.messages);

    @Test
    void mentorshipsAreListedByNameInTheOrderGiven() {
        UUID senior = UUID.randomUUID();
        UUID trainee = UUID.randomUUID();
        UUID other = UUID.randomUUID();

        MentorModel model = this.builder.build(
                List.of(new MentorshipEntry(senior, trainee), new MentorshipEntry(other, senior)),
                Map.of(senior, Optional.of("Senior"), trainee, Optional.of("Trainee"), other, Optional.of("Other")));

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_DIALOG_TITLE), model.title());
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_DIALOG_BODY), model.body());
        Assertions.assertEquals(2, model.rows().size());
        MentorRow first = model.rows().getFirst();
        Assertions.assertEquals(senior, first.mentor());
        Assertions.assertEquals(trainee, first.mentee());
        Assertions.assertEquals("Senior", first.mentorName());
        Assertions.assertEquals("Trainee", first.menteeName());
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_DIALOG_ROW,
                MessageContainer.value("mentor", "Senior"), MessageContainer.value("mentee", "Trainee")),
                first.label());
        Assertions.assertEquals(other, model.rows().get(1).mentor());
    }

    @Test
    void noMentorshipsSaysSoAndHasNoRows() {
        MentorModel model = this.builder.build(List.of(), Map.of());

        Assertions.assertEquals(this.messages.messageFor(MessageKeys.MENTOR_DIALOG_EMPTY), model.body());
        Assertions.assertTrue(model.rows().isEmpty());
    }
}
