package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.tickers.config.HelpMenuSettings;
import com.minecraftcitiesnetwork.tickers.config.MenuAction;
import com.minecraftcitiesnetwork.tickers.config.MenuButton;
import com.minecraftcitiesnetwork.tickers.config.TicketSettings;
import com.minecraftcitiesnetwork.tickers.type.TicketTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import org.jetbrains.annotations.NotNull;

/** Decides which help-menu buttons a player sees. Names no server type, so it tests without one. */
public final class HelpMenuBuilder {

    private final TicketTypes types;

    public HelpMenuBuilder(@NotNull TicketTypes types) {
        this.types = types;
    }

    /**
     * Keeps the buttons the viewer may see, in the configured order. Buttons with a problem, such
     * as a typo in a ticket type, are left out.
     */
    public @NotNull HelpMenuModel build(@NotNull HelpMenuSettings menu, @NotNull TicketSettings settings,
                                        @NotNull Predicate<String> hasPermission) {
        List<MenuButton> visible = new ArrayList<>();
        for (MenuButton button : menu.buttons()) {
            if (problem(menu, button).isEmpty() && button.permission().map(hasPermission::test).orElse(true)) {
                visible.add(button);
            }
        }
        return new HelpMenuModel(menu.title(), menu.intro(), menu.columns(), menu.width(), visible,
                menu.closeLabel(), menu.otherLabel(), menu.otherPlaceholder(),
                settings.description().maxLength(), settings.description().maxLines());
    }

    /** One line per button that will be hidden, saying why. Logged when the menu is loaded. */
    public @NotNull List<String> problems(@NotNull HelpMenuSettings menu) {
        List<String> problems = new ArrayList<>();
        for (MenuButton button : menu.buttons()) {
            problem(menu, button).ifPresent(problems::add);
        }
        return problems;
    }

    private @NotNull Optional<String> problem(@NotNull HelpMenuSettings menu, @NotNull MenuButton button) {
        for (MenuAction action : button.actions()) {
            if (action instanceof MenuAction.OpenTicket open) {
                if (this.types.byId(open.type()).isEmpty()) {
                    return Optional.of("help-menu.yml: the button '" + button.label() + "' opens the unknown ticket type '"
                            + open.type() + "' and is hidden");
                }
                if (open.category().isPresent() && menu.category(open.category().get()).isEmpty()) {
                    return Optional.of("help-menu.yml: the button '" + button.label() + "' uses the unknown category '"
                            + open.category().get() + "' and is hidden");
                }
            }
        }
        return Optional.empty();
    }
}
