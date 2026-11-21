package com.minecraftcitiesnetwork.tickers.dialog;

import net.kyori.adventure.text.Component;
import org.jetbrains.annotations.NotNull;

/**
 * One reward in the shop dialog.
 *
 * @param affordable whether the viewer's balance covers it; an unaffordable reward is still
 *                   clickable, so they are told how many more points they need
 */
public record ShopRow(@NotNull String rewardId, @NotNull Component label, @NotNull Component tooltip,
                      boolean affordable) {
}
