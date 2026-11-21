package com.minecraftcitiesnetwork.tickers.config;

import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;

class HelpMenuSettingsTest {

    @Test
    void theBundledMenuIsTheMockupsNineButtonsInTwoColumns() {
        HelpMenuSettings menu = TestMenus.shipped();

        Assertions.assertEquals(9, menu.buttons().size());
        Assertions.assertEquals(2, menu.columns());
        Assertions.assertEquals(300, menu.width());
        Assertions.assertEquals(9, menu.categories().size());
        Assertions.assertTrue(menu.title().contains("Staff Support"));
    }

    @Test
    void theBundledButtonsRunTheMockupsActions() {
        HelpMenuSettings menu = TestMenus.shipped();

        Assertions.assertEquals(List.of(new MenuAction.PlayerCommand("claimhelp")), menu.buttons().get(0).actions());
        Assertions.assertEquals(List.of(new MenuAction.OpenTicket("help", Optional.of("question"))),
                menu.buttons().get(3).actions());
        Assertions.assertEquals(List.of(new MenuAction.OpenTicket("report", Optional.of("report"))),
                menu.buttons().get(5).actions());
        Assertions.assertEquals(List.of(new MenuAction.SubmitOther()), menu.buttons().get(8).actions());
        // Regioning: a message, then a command.
        Assertions.assertInstanceOf(MenuAction.Message.class, menu.buttons().get(2).actions().get(0));
        Assertions.assertEquals(new MenuAction.PlayerCommand("compass 2023 87 3768"), menu.buttons().get(2).actions().get(1));
    }

    @Test
    void aCategoryLabelIsShownInItsOwnColourAndAnUnknownCategoryAsItsId() {
        HelpMenuSettings menu = TestMenus.shipped();

        Assertions.assertEquals("Question", PlainTextComponentSerializer.plainText().serialize(menu.categoryLabel("question")));
        Assertions.assertNotNull(menu.categoryLabel("question").color());
        Assertions.assertEquals("made-up", PlainTextComponentSerializer.plainText().serialize(menu.categoryLabel("made-up")));
    }

    @Test
    void aButtonWithAnUnknownActionIsRejectedWithItsPosition() {
        ConfigurateException thrown = Assertions.assertThrows(ConfigurateException.class, () -> HelpMenuSettings.read(
                TestMenus.node("""
                        title: 't'
                        intro: []
                        columns: 2
                        width: 300
                        close-label: 'c'
                        other:
                          label: 'o'
                          placeholder: 'p'
                        categories: {}
                        buttons:
                          - label: 'Broken'
                            tooltip: ''
                            actions:
                              - teleport: 'spawn'
                        """)));

        Assertions.assertTrue(thrown.getMessage().contains("buttons[0]"), thrown.getMessage());
        Assertions.assertTrue(thrown.getMessage().contains("teleport"), thrown.getMessage());
    }

    @Test
    void aPermissionIsOptional() {
        HelpMenuSettings menu = TestMenus.read("""
                title: 't'
                intro: ['one']
                columns: 1
                width: 200
                close-label: 'c'
                other:
                  label: 'o'
                  placeholder: 'p'
                categories:
                  vip:
                    label: '<gold>VIP'
                    description-required: true
                buttons:
                  - label: 'Open'
                    tooltip: 'tip'
                    actions:
                      - open-ticket: 'help vip'
                  - label: 'Staff only'
                    tooltip: 'tip'
                    permission: 'example.staff'
                    actions:
                      - message: 'hi'
                """);

        Assertions.assertEquals(Optional.empty(), menu.buttons().get(0).permission());
        Assertions.assertEquals(Optional.of("example.staff"), menu.buttons().get(1).permission());
        Assertions.assertTrue(menu.categories().get("vip").descriptionRequired());
    }
}
