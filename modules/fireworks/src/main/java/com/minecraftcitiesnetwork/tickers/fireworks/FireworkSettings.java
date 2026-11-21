package com.minecraftcitiesnetwork.tickers.fireworks;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.bukkit.DyeColor;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

/**
 * The fireworks module's config.yml.
 *
 * @param colors     the explosion's colours, as RGB
 * @param fadeColors the colours it fades to, as RGB
 * @param shape      one of {@link #SHAPES}
 */
public record FireworkSettings(@NotNull List<Integer> colors, @NotNull List<Integer> fadeColors, @NotNull String shape,
                               boolean trail, boolean flicker, int flightTicks, int viewDistance) {

    public static final Set<String> SHAPES = Set.of("SMALL_BALL", "LARGE_BALL", "STAR", "CREEPER", "BURST");

    private static final int MAX_FLIGHT_TICKS = 200;
    private static final int MAX_VIEW_DISTANCE = 256;
    private static final int HEX_RADIX = 16;

    public FireworkSettings {
        colors = List.copyOf(colors);
        fadeColors = List.copyOf(fadeColors);
    }

    /** @throws ConfigurateException naming the key that is wrong */
    public static @NotNull FireworkSettings read(@NotNull ConfigurationNode root) throws ConfigurateException {
        List<Integer> colors = colors(root, "colors");
        if (colors.isEmpty()) {
            throw new ConfigurateException("config.yml: colors needs at least one colour");
        }
        String shape = root.node("shape").getString("").toUpperCase(Locale.ROOT);
        if (!SHAPES.contains(shape)) {
            throw new ConfigurateException("config.yml: shape \"" + root.node("shape").getString("")
                    + "\" is not a shape. Use one of " + SHAPES.stream().sorted().toList());
        }
        return new FireworkSettings(colors, colors(root, "fade-colors"), shape, root.node("trail").getBoolean(),
                root.node("flicker").getBoolean(),
                Math.clamp(root.node("flight-ticks").getInt(20), 1, MAX_FLIGHT_TICKS),
                Math.clamp(root.node("view-distance").getInt(32), 1, MAX_VIEW_DISTANCE));
    }

    private static @NotNull List<Integer> colors(@NotNull ConfigurationNode root, @NotNull String key)
            throws ConfigurateException {
        List<Integer> colors = new ArrayList<>();
        for (ConfigurationNode node : root.node(key).childrenList()) {
            colors.add(color(key, node.getString("")));
        }
        return colors;
    }

    private static int color(@NotNull String key, @NotNull String raw) throws ConfigurateException {
        String value = raw.trim();
        try {
            if (value.startsWith("#") && value.length() == 7) {
                return Integer.parseInt(value.substring(1), HEX_RADIX);
            }
            return DyeColor.valueOf(value.toUpperCase(Locale.ROOT)).getFireworkColor().asRGB();
        } catch (IllegalArgumentException ex) {
            throw new ConfigurateException("config.yml: " + key + ": \"" + raw
                    + "\" is not a colour. Use a dye colour name such as LIME, or a hex colour such as #55ff55", ex);
        }
    }
}
