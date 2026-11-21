package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.ShopReward;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.jetbrains.annotations.NotNull;

/** Builds the shop dialog and its purchase confirmation. */
public final class ShopBuilder {

    private final MessageContainer messages;

    public ShopBuilder(@NotNull MessageContainer messages) {
        this.messages = messages;
    }

    /** The rewards the viewer may buy, in the configured order, marked by whether they can afford each. */
    public @NotNull ShopModel build(@NotNull ShopSettings shop, long balance, @NotNull Predicate<String> hasPermission) {
        List<ShopRow> rows = new ArrayList<>();
        for (ShopReward reward : shop.rewards()) {
            if (!reward.permission().map(hasPermission::test).orElse(true)) {
                continue;
            }
            boolean affordable = balance >= reward.cost();
            Component label = this.messages.messageFor(
                    affordable ? MessageKeys.SHOP_REWARD : MessageKeys.SHOP_REWARD_UNAFFORDABLE,
                    MessageContainer.markup("name", name(reward)),
                    MessageContainer.value("cost", String.valueOf(reward.cost())));
            rows.add(new ShopRow(reward.id(), label, MiniMessage.miniMessage().deserialize(reward.tooltip()), affordable));
        }
        Component subtitle = rows.isEmpty() ? this.messages.messageFor(MessageKeys.SHOP_EMPTY)
                : this.messages.messageFor(MessageKeys.SHOP_BALANCE, MessageContainer.value("balance", String.valueOf(balance)));
        return new ShopModel(this.messages.messageFor(MessageKeys.SHOP_TITLE), subtitle, rows);
    }

    /** The question asked before a purchase: the cost, and the balance afterwards. */
    public @NotNull ConfirmModel confirm(@NotNull ShopReward reward, long balance) {
        return new ConfirmModel(this.messages.messageFor(MessageKeys.SHOP_CONFIRM_TITLE),
                this.messages.messageFor(MessageKeys.SHOP_CONFIRM_BODY,
                        MessageContainer.markup("name", name(reward)),
                        MessageContainer.value("cost", String.valueOf(reward.cost())),
                        MessageContainer.value("after", String.valueOf(balance - reward.cost()))),
                this.messages.messageFor(MessageKeys.SHOP_BUY), this.messages.messageFor(MessageKeys.SHOP_CANCEL));
    }

    /** A reward's name is the server owner's own template, so parsing it is right. */
    private static @NotNull Component name(@NotNull ShopReward reward) {
        return MiniMessage.miniMessage().deserialize(reward.name());
    }
}
