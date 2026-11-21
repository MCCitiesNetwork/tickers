package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.TestMenus;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketFormBuilderTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final HelpMenuSettings menu = TestMenus.shipped();
    private final TicketTypes types = new TicketTypes(new DescriptionRules(new AtomicReference<>(TestSettings.defaults())));
    private final TicketFormBuilder builder = new TicketFormBuilder(this.messages);

    @Test
    void aReportFormHasAPlayerFieldThenARequiredMultilineDescription() {
        TicketFormModel form = this.builder.build(this.types.report(), "report", this.menu, TestSettings.defaults(), Map.of());

        Assertions.assertEquals(List.of(FormField.Kind.PLAYER, FormField.Kind.TEXT),
                form.fields().stream().map(FormField::kind).toList());
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.DIALOG_REPORT_PLAYER_LABEL), form.fields().get(0).label());
        Assertions.assertTrue(form.fields().get(1).required());
        Assertions.assertEquals(1000, form.maxLength());
        Assertions.assertEquals(8, form.maxLines());
    }

    @Test
    void aHelpFormFollowsItsCategorysDescriptionRequiredAndIsTitledWithTheCategory() {
        TicketFormModel question = this.builder.build(this.types.help(), "question", this.menu, TestSettings.defaults(), Map.of());
        TicketFormModel general = this.builder.build(this.types.help(), "general", this.menu, TestSettings.defaults(), Map.of());

        Assertions.assertTrue(question.fields().getFirst().required());
        Assertions.assertFalse(general.fields().getFirst().required());
        Assertions.assertEquals("Question", PlainTextComponentSerializer.plainText().serialize(question.title()));
        Assertions.assertEquals("help", question.type());
        Assertions.assertEquals("question", question.category());
    }

    @Test
    void whatThePlayerAlreadyTypedIsKeptWhenTheFormIsShownAgain() {
        TicketFormModel form = this.builder.build(this.types.report(), "report", this.menu, TestSettings.defaults(),
                Map.of("reported", "Griefer", "description", "broke my door"));

        Assertions.assertEquals(List.of("Griefer", "broke my door"),
                form.fields().stream().map(FormField::initial).toList());
    }
}
