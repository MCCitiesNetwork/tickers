package com.minecraftcitiesnetwork.tickers.config;

import java.util.List;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.BasicConfigurationNode;
import org.spongepowered.configurate.ConfigurateException;
import org.spongepowered.configurate.ConfigurationNode;

class ConfigKeyGapsTest {

    @Test
    void aKeyInTheBundledFileButNotTheOperatorsIsReported() throws ConfigurateException {
        ConfigurationNode bundled = BasicConfigurationNode.root();
        bundled.node("a", "b").set(1);
        bundled.node("c").set(2);
        ConfigurationNode operator = BasicConfigurationNode.root();
        operator.node("c").set(5);

        Assertions.assertEquals(List.of("a.b"), ConfigKeyGaps.missingKeys(bundled, operator));
    }

    @Test
    void aFileWithEveryKeyReportsNothing() throws ConfigurateException {
        ConfigurationNode bundled = BasicConfigurationNode.root();
        bundled.node("a").set(1);

        Assertions.assertEquals(List.of(), ConfigKeyGaps.missingKeys(bundled, bundled.copy()));
    }
}
