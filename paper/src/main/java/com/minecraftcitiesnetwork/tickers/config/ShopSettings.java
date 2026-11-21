package com.minecraftcitiesnetwork.tickers.config;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * shop.yml. Its rewards are invented by the server owner, so the file is read by hand. Reloadable.
 *
 * @param enabled        when false, no points are earned and nothing about the shop is shown
 * @param pointsClose    points for each credited staff member when a ticket is closed as resolved
 * @param pointsThumbsUp further points for each of them when the owner gives a thumbs up
 * @param rewards        in the order the file lists them
 */
public record ShopSettings(boolean enabled, long pointsClose, long pointsThumbsUp,
                           @NotNull List<ShopReward> rewards) {

    public ShopSettings {
        rewards = List.copyOf(rewards);
        pointsClose = Math.max(0, pointsClose);
        pointsThumbsUp = Math.max(0, pointsThumbsUp);
    }

    public @NotNull Optional<ShopReward> reward(@NotNull String id) {
        return this.rewards.stream().filter(reward -> reward.id().equals(id)).findFirst();
    }

    /** @throws ConfigurateException naming the first reward that is missing something or malformed */
    public static @NotNull ShopSettings read(@NotNull ConfigurationNode root) throws ConfigurateException {
        List<ShopReward> rewards = new ArrayList<>();
        for (Map.Entry<Object, ? extends ConfigurationNode> entry : root.node("rewards").childrenMap().entrySet()) {
            String id = String.valueOf(entry.getKey());
            String path = "shop.yml: rewards." + id;
            ConfigurationNode node = entry.getValue();
            String name = node.node("name").getString();
            if (name == null) {
                throw new ConfigurateException(path + ".name is missing");
            }
            long cost = node.node("cost").getLong();
            if (cost < 1) {
                throw new ConfigurateException(path + ".cost must be at least 1");
            }
            List<String> commands = new ArrayList<>();
            for (ConfigurationNode command : node.node("commands").childrenList()) {
                String text = command.getString("").trim();
                if (!text.isEmpty()) {
                    commands.add(text.startsWith("/") ? text.substring(1) : text);
                }
            }
            if (commands.isEmpty()) {
                throw new ConfigurateException(path + ".commands is empty: a reward must run at least one command");
            }
            String permission = node.node("permission").getString();
            rewards.add(new ShopReward(id, name, node.node("tooltip").getString(""), cost,
                    Optional.ofNullable(permission).filter(value -> !value.isBlank()), commands));
        }
        return new ShopSettings(root.node("enabled").getBoolean(), root.node("points", "close").getLong(),
                root.node("points", "thumbs-up").getLong(), rewards);
    }
}
