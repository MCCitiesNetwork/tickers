package com.minecraftcitiesnetwork.tickers.command;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import org.jetbrains.annotations.NotNull;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

class PermissionsDeclaredTest {

    @Test
    void everyPermissionConstantIsDeclaredWithADescriptionAndADefault() throws IOException, IllegalAccessException {
        ConfigurationNode declared = descriptor().node("permissions");
        for (String permission : constants()) {
            // Configurate would split a dotted key into a path, so the node is looked up as one key.
            ConfigurationNode node = declared.node(permission);
            Assertions.assertFalse(node.virtual(), permission + " is not declared in paper-plugin.yml");
            Assertions.assertFalse(node.node("description").getString("").isBlank(), permission + " has no description");
            Assertions.assertFalse(node.node("default").virtual(), permission + " has no default");
        }
    }

    @Test
    void playerPermissionsDefaultToEveryoneAndStaffPermissionsToOperators() throws IOException {
        ConfigurationNode declared = descriptor().node("permissions");

        Assertions.assertEquals("true", declared.node(Permissions.OPEN).node("default").getString());
        Assertions.assertEquals("op", declared.node(Permissions.STAFF).node("default").getString());
        Assertions.assertEquals("op", declared.node(Permissions.REJECT).node("default").getString());
        Assertions.assertEquals("op", declared.node(Permissions.STATS_OTHERS).node("default").getString());
        Assertions.assertEquals("op", declared.node(Permissions.POINTS_ADJUST).node("default").getString());
        Assertions.assertTrue(declared.node(Permissions.STAFF_ALL).node("children").node(Permissions.SHOP).getBoolean());
        Assertions.assertTrue(declared.node(Permissions.STAFF_ALL).node("children").node(Permissions.RESET).getBoolean());
        Assertions.assertTrue(declared.node(Permissions.STAFF_ALL).node("children").node(Permissions.STAFF).getBoolean());
        Assertions.assertTrue(declared.node(Permissions.PLAYER_ALL).node("children").node(Permissions.OPEN).getBoolean());
    }

    private static @NotNull List<String> constants() throws IllegalAccessException {
        List<String> values = new ArrayList<>();
        for (Field field : Permissions.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) && field.getType() == String.class) {
                values.add((String) field.get(null));
            }
        }
        Assertions.assertTrue(values.size() > 10, "reflection found too few permissions; the walk is broken");
        return values;
    }

    private static @NotNull ConfigurationNode descriptor() throws IOException {
        try (InputStream stream = PermissionsDeclaredTest.class.getResourceAsStream("/paper-plugin.yml")) {
            Assertions.assertNotNull(stream);
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return YamlConfigurationLoader.builder().source(() -> reader).build().load();
        }
    }
}
