package com.minecraftcitiesnetwork.tickers.dialog;

import com.minecraftcitiesnetwork.pluginInfrastructure.configurate.MessageContainer;
import com.minecraftcitiesnetwork.tickers.config.ShopSettings;
import com.minecraftcitiesnetwork.tickers.config.TestShops;
import com.minecraftcitiesnetwork.tickers.message.MessageKeys;
import com.minecraftcitiesnetwork.tickers.message.TestMessages;
import java.util.List;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

class ShopBuilderTest {

    private final MessageContainer messages = TestMessages.shipped();
    private final ShopBuilder builder = new ShopBuilder(this.messages);

    @Test
    void aRewardTheStaffMemberCannotAffordIsMarked() {
        ShopModel model = this.builder.build(TestShops.shipped(), 5, permission -> true);

        Assertions.assertEquals(List.of("cookie", "money"), model.rows().stream().map(ShopRow::rewardId).toList());
        Assertions.assertTrue(model.rows().get(0).affordable());
        Assertions.assertFalse(model.rows().get(1).affordable());
        Assertions.assertEquals("A bag of cookies · 3 points",
                PlainTextComponentSerializer.plainText().serialize(model.rows().get(0).label()));
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.SHOP_BALANCE, MessageContainer.value("balance", "5")),
                model.subtitle());
    }

    @Test
    void aRewardBehindAPermissionIsHiddenFromStaffWithoutIt() {
        ShopSettings shop = TestShops.read("""
                enabled: true
                points:
                  resolve: 1
                  reject: 1
                rewards:
                  open:
                    name: 'Open'
                    tooltip: ''
                    cost: 1
                    commands: ['say hi']
                  senior:
                    name: 'Senior'
                    tooltip: ''
                    cost: 1
                    permission: 'example.senior'
                    commands: ['say hi']
                """);

        Assertions.assertEquals(List.of("open"),
                this.builder.build(shop, 9, permission -> false).rows().stream().map(ShopRow::rewardId).toList());
        Assertions.assertEquals(2, this.builder.build(shop, 9, permission -> true).rows().size());
    }

    @Test
    void theConfirmationShowsTheCostAndTheBalanceAfterwards() {
        ConfirmModel confirm = this.builder.confirm(TestShops.shipped().reward("cookie").orElseThrow(), 5);

        String body = PlainTextComponentSerializer.plainText().serialize(confirm.body());
        Assertions.assertTrue(body.contains("Cost: 3 points"), body);
        Assertions.assertTrue(body.contains("Balance afterwards: 2 points"), body);
    }

    @Test
    void anEmptyShopSaysSo() {
        ShopModel model = this.builder.build(new ShopSettings(true, 1, 1, List.of()), 5, permission -> true);

        Assertions.assertTrue(model.rows().isEmpty());
        Assertions.assertEquals(this.messages.messageFor(MessageKeys.SHOP_EMPTY), model.subtitle());
    }
}
