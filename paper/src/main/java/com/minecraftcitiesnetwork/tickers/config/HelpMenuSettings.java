package com.minecraftcitiesnetwork.tickers.config;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * help-menu.yml. Its buttons and categories are invented by the server owner, so the file is
 * read by hand rather than into a fixed record. Reloadable.
 *
 * @param categories in the order the file lists them
 */
public record HelpMenuSettings(@NotNull String title, @NotNull List<String> intro, int columns, int width,
                               @NotNull String closeLabel, @NotNull String otherLabel,
                               @NotNull String otherPlaceholder, @NotNull Map<String, MenuCategory> categories,
                               @NotNull List<MenuButton> buttons) {

    /** The category a ticket opened from the "other" box goes under. */
    public static final String OTHER_CATEGORY = "other";

    private static final int DEFAULT_COLUMNS = 2;
    private static final int DEFAULT_WIDTH = 300;

    public HelpMenuSettings {
        intro = List.copyOf(intro);
        buttons = List.copyOf(buttons);
        if (columns <= 0) {
            columns = DEFAULT_COLUMNS;
        }
        if (width <= 0) {
            width = DEFAULT_WIDTH;
        }
    }

    /** How a category is shown: its label in its own colour, or the bare id when it is not defined. */
    public @NotNull Component categoryLabel(@NotNull String id) {
        MenuCategory category = this.categories.get(id);
        if (category == null) {
            return Component.text(id);
        }
        // The label is the server owner's own template, not player input, so parsing it is right.
        return MiniMessage.miniMessage().deserialize(category.label());
    }

    public @NotNull Optional<MenuCategory> category(@NotNull String id) {
        return Optional.ofNullable(this.categories.get(id));
    }

    /** @throws ConfigurateException naming the first entry that is missing or malformed */
    public static @NotNull HelpMenuSettings read(@NotNull ConfigurationNode root) throws ConfigurateException {
        Map<String, MenuCategory> categories = new LinkedHashMap<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("categories").childrenMap().entrySet()) {
            String id = String.valueOf(entry.getKey());
            categories.put(id, new MenuCategory(id, required(entry.getValue().node("label"), "categories." + id + ".label"),
                    entry.getValue().node("description-required").getBoolean(false)));
        }
        List<MenuButton> buttons = new ArrayList<>();
        List<? extends ConfigurationNode> buttonNodes = root.node("buttons").childrenList();
        for (int index = 0; index < buttonNodes.size(); index++) {
            buttons.add(readButton(buttonNodes.get(index), "buttons[" + index + "]"));
        }
        List<String> intro = new ArrayList<>();
        for (ConfigurationNode line : root.node("intro").childrenList()) {
            intro.add(line.getString(""));
        }
        return new HelpMenuSettings(required(root.node("title"), "title"), intro, root.node("columns").getInt(),
                root.node("width").getInt(), required(root.node("close-label"), "close-label"),
                required(root.node("other", "label"), "other.label"),
                required(root.node("other", "placeholder"), "other.placeholder"),
                java.util.Collections.unmodifiableMap(categories), buttons);
    }

    private static @NotNull MenuButton readButton(@NotNull ConfigurationNode node, @NotNull String path)
            throws ConfigurateException {
        List<MenuAction> actions = new ArrayList<>();
        List<? extends ConfigurationNode> actionNodes = node.node("actions").childrenList();
        for (int index = 0; index < actionNodes.size(); index++) {
            actions.add(readAction(actionNodes.get(index), path + ".actions[" + index + "]"));
        }
        if (actions.isEmpty()) {
            throw new ConfigurateException("help-menu.yml: " + path + " has no actions");
        }
        String permission = node.node("permission").getString();
        return new MenuButton(required(node.node("label"), path + ".label"), node.node("tooltip").getString(""),
                Optional.ofNullable(permission).filter(value -> !value.isBlank()), actions);
    }

    private static @NotNull MenuAction readAction(@NotNull ConfigurationNode node, @NotNull String path)
            throws ConfigurateException {
        Map<Object, ? extends ConfigurationNode> entries = node.childrenMap();
        if (entries.size() != 1) {
            throw new ConfigurateException("help-menu.yml: " + path + " must have exactly one action");
        }
        Map.Entry<Object, ? extends ConfigurationNode> entry = entries.entrySet().iterator().next();
        String kind = String.valueOf(entry.getKey());
        String value = entry.getValue().getString("");
        return switch (kind) {
            case "message" -> new MenuAction.Message(value);
            case "player-command" -> new MenuAction.PlayerCommand(value.startsWith("/") ? value.substring(1) : value);
            case "open-ticket" -> {
                String[] parts = value.trim().split("\\s+", 2);
                if (parts[0].isEmpty()) {
                    throw new ConfigurateException("help-menu.yml: " + path + ".open-ticket needs a ticket type");
                }
                yield new MenuAction.OpenTicket(parts[0], parts.length > 1 ? Optional.of(parts[1]) : Optional.empty());
            }
            case "submit-other" -> new MenuAction.SubmitOther();
            default -> throw new ConfigurateException("help-menu.yml: " + path + " has an unknown action '" + kind
                    + "'. Use message, player-command, open-ticket or submit-other.");
        };
    }

    private static @NotNull String required(@NotNull ConfigurationNode node, @NotNull String path)
            throws ConfigurateException {
        String value = node.getString();
        if (value == null) {
            throw new ConfigurateException("help-menu.yml: " + path + " is missing");
        }
        return value;
    }
}
