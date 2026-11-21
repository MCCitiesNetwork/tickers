package com.minecraftcitiesnetwork.tickers.config;

import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class ShopSettingsTest {

    @Test
    void theBundledShopIsOnWithOnePointForAResolvedTicketAndOneForARejectedOne() {
        ShopSettings shop = TestShops.shipped();

        Assertions.assertTrue(shop.enabled());
        Assertions.assertEquals(1, shop.pointsResolve());
        Assertions.assertEquals(1, shop.pointsReject());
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
                          resolve: 1
                          reject: 1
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
                  resolve: 1
                  reject: 1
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
                  resolve: 0
                  reject: 5
                rewards:
                  vip:
                    name: '<gold>VIP'
                    tooltip: 'A rank'
                    cost: 50
                    permission: 'example.senior'
                    commands: ['lp user <player> parent add vip', 'say <uuid>']
                """);

        Assertions.assertFalse(shop.enabled());
        Assertions.assertEquals(0, shop.pointsResolve());
        Assertions.assertEquals(5, shop.pointsReject());
        Assertions.assertEquals(Optional.of("example.senior"), shop.rewards().getFirst().permission());
        Assertions.assertEquals(2, shop.rewards().getFirst().commands().size());
    }
}
