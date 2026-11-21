package com.minecraftcitiesnetwork.tickers.fireworks;

import com.minecraftcitiesnetwork.tickers.ModuleManifests;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.bukkit.DyeColor;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class FireworkSettingsTest {

    private static @NotNull FireworkSettings read(@NotNull String yaml) throws ConfigurateException {
        return FireworkSettings.read(YamlConfigurationLoader.builder()
                .source(() -> new BufferedReader(new StringReader(yaml))).build().load());
    }

    @Test
    void theBundledConfigParsesToAGreenCreeperThatFadesToWhite() throws IOException {
        try (InputStream stream = FireworkSettingsTest.class.getResourceAsStream("/config.yml")) {
            Assertions.assertNotNull(stream);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            FireworkSettings bundled = FireworkSettings.read(YamlConfigurationLoader.builder().source(() -> reader)
                    .build().load());

            Assertions.assertEquals(new FireworkSettings(List.of(DyeColor.LIME.getFireworkColor().asRGB()),
                    List.of(DyeColor.WHITE.getFireworkColor().asRGB()), "CREEPER", true, false, 20, 32), bundled);
        }
    }

    @Test
    void anUnknownShapeIsRejectedWithItsPath() {
        ConfigurateException thrown = Assertions.assertThrows(ConfigurateException.class, () -> read("""
                colors: [LIME]
                shape: HEART
                """));

        Assertions.assertTrue(thrown.getMessage().contains("shape") && thrown.getMessage().contains("HEART"),
                thrown.getMessage());
    }

    @Test
    void coloursMayBeNamesOrHexAndAnythingElseIsRejectedNamingTheKey() throws ConfigurateException {
        FireworkSettings mixed = read("""
                colors: [red, "#55ff55"]
                fade-colors: []
                shape: star
                """);

        Assertions.assertEquals(List.of(DyeColor.RED.getFireworkColor().asRGB(), 0x55ff55), mixed.colors());
        Assertions.assertEquals("STAR", mixed.shape());
        ConfigurateException thrown = Assertions.assertThrows(ConfigurateException.class, () -> read("""
                colors: [LIME]
                fade-colors: [sparkly]
                shape: STAR
                """));
        Assertions.assertTrue(thrown.getMessage().contains("fade-colors") && thrown.getMessage().contains("sparkly"),
                thrown.getMessage());
        Assertions.assertThrows(ConfigurateException.class, () -> read("""
                colors: []
                shape: STAR
                """));
    }

    @Test
    void sillyNumbersAreBroughtIntoRange() throws ConfigurateException {
        FireworkSettings clamped = read("""
                colors: [LIME]
                shape: BURST
                flight-ticks: 0
                view-distance: 100000
                """);

        Assertions.assertEquals(1, clamped.flightTicks());
        Assertions.assertEquals(256, clamped.viewDistance());
    }

    @Test
    void theManifestUsesKebabCaseKeysAndTheHostClass() {
        ModuleManifests.assertValid(FireworkSettingsTest.class, "fireworks", FireworksModule.class, true);
    }
}
