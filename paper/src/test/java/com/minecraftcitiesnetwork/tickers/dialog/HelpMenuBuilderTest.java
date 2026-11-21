package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.MenuButton;
import com.minecraftcitiesnetwork.tickers.config.TestMenus;
import com.minecraftcitiesnetwork.tickers.config.TestSettings;
import com.minecraftcitiesnetwork.tickers.ticket.DescriptionRules;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class HelpMenuBuilderTest {

    private static final String MENU = """
            title: 't'
            intro: []
            columns: 2
            width: 300
            close-label: 'c'
            other:
              label: 'o'
              placeholder: 'p'
            categories:
              question:
                label: 'Question'
                description-required: false
            buttons:
              - label: 'Everyone'
                tooltip: ''
                actions:
                  - open-ticket: 'help question'
              - label: 'Staff only'
                tooltip: ''
                permission: 'example.staff'
                actions:
                  - message: 'hi'
              - label: 'Unknown type'
                tooltip: ''
                actions:
                  - open-ticket: 'appeal question'
              - label: 'Unknown category'
                tooltip: ''
                actions:
                  - open-ticket: 'help nothing'
            """;

    private final HelpMenuBuilder builder = new HelpMenuBuilder(
            new TicketTypes(new DescriptionRules(new AtomicReference<>(TestSettings.defaults()))));
    private final HelpMenuSettings menu = TestMenus.read(MENU);

    @Test
    void aButtonWithAPermissionIsHiddenFromPlayersWithoutIt() {
        List<String> forPlayer = labels(this.builder.build(this.menu, TestSettings.defaults(), permission -> false));
        List<String> forStaff = labels(this.builder.build(this.menu, TestSettings.defaults(), permission -> true));

        Assertions.assertEquals(List.of("Everyone"), forPlayer);
        Assertions.assertEquals(List.of("Everyone", "Staff only"), forStaff);
    }

    @Test
    void buttonsNamingAnUnknownTypeOrCategoryAreReportedAsProblems() {
        List<String> problems = this.builder.problems(this.menu);

        Assertions.assertEquals(2, problems.size());
        Assertions.assertTrue(problems.get(0).contains("Unknown type") && problems.get(0).contains("appeal"), problems.get(0));
        Assertions.assertTrue(problems.get(1).contains("Unknown category") && problems.get(1).contains("nothing"), problems.get(1));
    }

    @Test
    void theShippedMenuHasNoProblemsAndKeepsItsButtonOrder() {
        HelpMenuSettings shipped = TestMenus.shipped();

        Assertions.assertEquals(List.of(), this.builder.problems(shipped));
        HelpMenuModel model = this.builder.build(shipped, TestSettings.defaults(), permission -> false);
        Assertions.assertEquals(shipped.buttons(), model.buttons());
    }

    private static List<String> labels(HelpMenuModel model) {
        return model.buttons().stream().map(MenuButton::label).toList();
    }
}
