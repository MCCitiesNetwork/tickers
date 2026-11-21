package com.minecraftcitiesnetwork.tickers.type;

import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class TicketTypesTest {

    private final TicketTypes types = new TicketTypes(
            new DescriptionRules(new AtomicReference<>(TestSettings.defaults())));

    @Test
    void helpAndReportLimitKeysLetOneHelpTicketAndReportsAboutDifferentPlayersCoexist() {
        UUID owner = UUID.randomUUID();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();

        Assertions.assertEquals(Optional.of("help:" + owner), this.types.help().limitKey(owner, new HelpDetails()));
        Assertions.assertEquals(Optional.of("report:" + owner + ":" + first),
                this.types.report().limitKey(owner, new ReportDetails(first)));
        Assertions.assertNotEquals(this.types.report().limitKey(owner, new ReportDetails(first)),
                this.types.report().limitKey(owner, new ReportDetails(second)));
    }

    @Test
    void aValidHelpRequestKeepsItsCleanedDescription() {
        OpenRequest request = new OpenRequest(UUID.randomUUID(), "question", false,
                Map.of("description", "  where is spawn? "), Map.of());

        Validation.Valid<HelpDetails> valid = Assertions.assertInstanceOf(Validation.Valid.class,
                this.types.help().validate(request));
        Assertions.assertEquals("where is spawn?", valid.description());
    }

    @Test
    void aHelpRequestWithNoDescriptionIsInvalidOnlyWhenTheCategoryRequiresOne() {
        UUID owner = UUID.randomUUID();
        OpenRequest optional = new OpenRequest(owner, "question", false, Map.of(), Map.of());
        OpenRequest required = new OpenRequest(owner, "question", true, Map.of(), Map.of());

        Assertions.assertInstanceOf(Validation.Valid.class, this.types.help().validate(optional));
        Validation.Invalid<HelpDetails> invalid = Assertions.assertInstanceOf(Validation.Invalid.class,
                this.types.help().validate(required));
        Assertions.assertEquals(MessageKeys.OPEN_DESCRIPTION_REQUIRED, invalid.messageKey());
    }

    @Test
    void reportingYourselfIsInvalid() {
        UUID owner = UUID.randomUUID();
        OpenRequest request = new OpenRequest(owner, "report", true, Map.of("description", "griefing"),
                Map.of("reported", owner));

        Validation.Invalid<ReportDetails> invalid = Assertions.assertInstanceOf(Validation.Invalid.class,
                this.types.report().validate(request));
        Assertions.assertEquals(MessageKeys.REPORT_SELF, invalid.messageKey());
    }

    @Test
    void aReportAlwaysNeedsADescription() {
        OpenRequest request = new OpenRequest(UUID.randomUUID(), "report", false, Map.of(),
                Map.of("reported", UUID.randomUUID()));

        Validation.Invalid<ReportDetails> invalid = Assertions.assertInstanceOf(Validation.Invalid.class,
                this.types.report().validate(request));
        Assertions.assertEquals(MessageKeys.OPEN_DESCRIPTION_REQUIRED, invalid.messageKey());
    }

    @Test
    void aReportFormHasAPlayerFieldThenARequiredDescription() {
        List<TypeField> fields = this.types.report().fields(false);

        Assertions.assertEquals(new TypeField.PlayerField("reported", MessageKeys.DIALOG_REPORT_PLAYER_LABEL), fields.get(0));
        Assertions.assertEquals(new TypeField.TextField("description", MessageKeys.DIALOG_DESCRIPTION_LABEL, true), fields.get(1));
    }

    @Test
    void aReportsEventDataNamesTheReportedPlayerAndAHelpTicketsIsEmpty() {
        UUID reported = UUID.randomUUID();

        Assertions.assertEquals(Map.of("reported", reported.toString()),
                this.types.report().eventData(new ReportDetails(reported)));
        Assertions.assertEquals(Map.of(), this.types.help().eventData(new HelpDetails()));
    }

    @Test
    void typesAreFoundByIdAndAnUnknownIdIsEmpty() {
        Assertions.assertEquals(Optional.of(this.types.help()), this.types.byId("help"));
        Assertions.assertEquals(Optional.of(this.types.report()), this.types.byId("report"));
        Assertions.assertTrue(this.types.byId("appeal").isEmpty());
    }
}
