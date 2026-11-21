package com.minecraftcitiesnetwork.tickers.config;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ShopSettingsTest {

    @Test
    void theBundledShopIsOnWithOnePointForAClosedTicketAndTwoForAThumbsUp() {
        ShopSettings shop = TestShops.shipped();

        Assertions.assertTrue(shop.enabled());
        Assertions.assertEquals(1, shop.pointsClose());
        Assertions.assertEquals(2, shop.pointsThumbsUp());
        Assertions.assertEquals(List.of("cookie", "money"), shop.rewards().stream().map(ShopReward::id).toList());
        Assertions.assertEquals(3, shop.reward("cookie").orElseThrow().cost());
        Assertions.assertEquals(List.of("give <player> cookie 16"), shop.reward("cookie").orElseThrow().commands());
        Assertions.assertEquals(Optional.empty(), shop.reward("cookie").orElseThrow().permission());
        Assertions.assertTrue(shop.reward("nothing").isEmpty());
    }

    @Test
    void aRewardWithNoCommandsIsRejectedWithItsPath() {
        ConfigurateException thrown = Assertions.assertThrows(ConfigurateException.class, () -> ShopSettings.read(
                YamlConfigurationLoader.builder().source(() -> new java.io.BufferedReader(new java.io.StringReader("""
                        enabled: true
                        points:
                          close: 1
                          thumbs-up: 2
                        rewards:
                          empty:
                            name: 'Nothing'
                            tooltip: ''
                            cost: 1
                            commands: []
                        """))).build().load()));

        Assertions.assertTrue(thrown.getMessage().contains("rewards.empty"), thrown.getMessage());
    }

    @Test
    void aRewardThatCostsNothingIsRejected() {
        Assertions.assertThrows(java.io.UncheckedIOException.class, () -> TestShops.read("""
                enabled: true
                points:
                  close: 1
                  thumbs-up: 2
                rewards:
                  free:
                    name: 'Free'
                    tooltip: ''
                    cost: 0
                    commands: ['say hi']
                """));
    }

    @Test
    void aRewardMayNeedAPermission() {
        ShopSettings shop = TestShops.read("""
                enabled: false
                points:
                  close: 0
                  thumbs-up: 5
                rewards:
                  vip:
                    name: '<gold>VIP'
                    tooltip: 'A rank'
                    cost: 50
                    permission: 'example.senior'
                    commands: ['lp user <player> parent add vip', 'say <uuid>']
                """);

        Assertions.assertFalse(shop.enabled());
        Assertions.assertEquals(0, shop.pointsClose());
        Assertions.assertEquals(Optional.of("example.senior"), shop.rewards().getFirst().permission());
        Assertions.assertEquals(2, shop.rewards().getFirst().commands().size());
    }
}
