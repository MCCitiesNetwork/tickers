package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.tickers.LoggedTasks;
import com.minecraftcitiesnetwork.tickers.command.StatsReplies;
import com.minecraftcitiesnetwork.tickers.config.ShopReward;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.shop.PointsService;
import com.minecraftcitiesnetwork.tickers.shop.PurchaseResult;
import java.util.Optional;
import java.util.concurrent.Executor;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.jetbrains.annotations.NotNull;

/**
 * The rewards shop: the list, the confirmation, and running a bought reward's commands.
 * Server-only; the rules are in {@link ShopBuilder} and the points service.
 */
public final class ShopDialogs {

    private final DialogRenderer renderer;
    private final ShopBuilder builder;
    private final PointsService points;
    private final StatsReplies replies;
    private final AtomicReference<ShopSettings> shop;
    private final Executor mainThread;
    private final Logger logger;

    public ShopDialogs(@NotNull DialogRenderer renderer, @NotNull ShopBuilder builder, @NotNull PointsService points,
                       @NotNull StatsReplies replies, @NotNull AtomicReference<ShopSettings> shop,
                       @NotNull Executor mainThread, @NotNull Logger logger) {
        this.renderer = renderer;
        this.builder = builder;
        this.points = points;
        this.replies = replies;
        this.shop = shop;
        this.mainThread = mainThread;
        this.logger = logger;
    }

    public void open(@NotNull Player staff) {
        this.points.balance(staff.getUniqueId()).thenAcceptAsync(balance -> {
            if (!staff.isOnline()) {
                return;
            }
            ShopModel model = this.builder.build(this.shop.get(), balance, staff::hasPermission);
            staff.showDialog(this.renderer.shop(model, this::chosen));
        }, this.mainThread).exceptionally(thrown -> failed(staff, thrown));
    }

    private void chosen(@NotNull Player staff, @NotNull String rewardId) {
        Optional<ShopReward> reward = this.shop.get().reward(rewardId);
        if (reward.isEmpty()) {
            staff.sendMessage(this.replies.purchase(new PurchaseResult.NoSuchReward(rewardId)));
            return;
        }
        this.points.balance(staff.getUniqueId()).thenAcceptAsync(balance -> {
            if (!staff.isOnline()) {
                return;
            }
            if (balance < reward.get().cost()) {
                // No point asking them to confirm something they cannot afford.
                staff.sendMessage(this.replies.purchase(new PurchaseResult.NotEnough(reward.get().cost() - balance)));
                return;
            }
            staff.showDialog(this.renderer.confirm(this.builder.confirm(reward.get(), balance),
                    buyer -> buy(buyer, rewardId)));
        }, this.mainThread).exceptionally(thrown -> failed(staff, thrown));
    }

    private void buy(@NotNull Player staff, @NotNull String rewardId) {
        String name = staff.getName();
        String uuid = staff.getUniqueId().toString();
        this.points.purchase(staff.getUniqueId(), rewardId).thenAcceptAsync(result -> {
            if (result instanceof PurchaseResult.Bought bought) {
                // The points are already taken, so the commands run even if the buyer has just left.
                for (String command : bought.reward().commands()) {
                    String filled = command.replace("<player>", name).replace("<uuid>", uuid);
                    try {
                        staff.getServer().dispatchCommand(staff.getServer().getConsoleSender(), filled);
                    } catch (RuntimeException ex) {
                        this.logger.log(Level.SEVERE, "The reward '" + rewardId + "' was paid for by " + name
                                + ", but its command failed: " + filled, ex);
                    }
                }
            }
            if (staff.isOnline()) {
                staff.sendMessage(this.replies.purchase(result));
            }
        }, this.mainThread).exceptionally(thrown -> failed(staff, thrown));
    }

    private Void failed(@NotNull Player staff, @NotNull Throwable thrown) {
        LoggedTasks.logUnlessLogged(this.logger, "finish what a player asked for in a dialog", thrown);
        this.mainThread.execute(() -> {
            if (staff.isOnline()) {
                staff.sendMessage(this.replies.message(MessageKeys.COMMON_ERROR));
            }
        });
        return null;
    }
}
