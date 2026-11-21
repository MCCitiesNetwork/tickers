package com.minecraftcitiesnetwork.tickers.shop;

import com.minecraftcitiesnetwork.tickers.config.ShopReward;
import org.jetbrains.annotations.NotNull;

/** What happened when a staff member tried to buy a reward. */
public sealed interface PurchaseResult {

    /** The points are taken. The caller now runs the reward's commands. */
    record Bought(@NotNull ShopReward reward, long balanceAfter) implements PurchaseResult {
    }

    /** @param needed how many more points the reward costs than they have */
    record NotEnough(long needed) implements PurchaseResult {
    }

    record ShopClosed() implements PurchaseResult {
    }

    /** The reward was removed from the shop, perhaps since the dialog was opened. */
    record NoSuchReward(@NotNull String id) implements PurchaseResult {
    }
}
