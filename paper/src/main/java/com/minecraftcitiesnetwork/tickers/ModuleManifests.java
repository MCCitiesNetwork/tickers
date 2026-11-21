package com.minecraftcitiesnetwork.tickers;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.util.Set;
import org.jetbrains.annotations.NotNull;
import org.spongepowered.configurate.ConfigurationNode;
import org.spongepowered.configurate.yaml.YamlConfigurationLoader;

/**
 * Checks a feature module's manifest the way the module loader reads it. Every module's tests
 * call this, because a wrong manifest fails silently: the loader logs a warning and skips the
 * module, and the server runs on without it.
 */
public final class ModuleManifests {

    private static final Set<String> KEYS = Set.of("module-name", "entry-class", "author", "expected-plugin-class",
            "reloadable");

    private ModuleManifests() {
    }

    /**
     * @param anchor a class in the module, whose class loader holds the manifest
     * @throws AssertionError saying what is wrong with the manifest
     */
    public static void assertValid(@NotNull Class<?> anchor, @NotNull String moduleName, @NotNull Class<?> entryClass,
                                   boolean reloadable) {
        ConfigurationNode manifest = read(anchor);
        Set<Object> keys = manifest.childrenMap().keySet();
        check(keys.equals(KEYS), "the manifest must have exactly the keys " + KEYS + " but has " + keys);
        check(moduleName.equals(manifest.node("module-name").getString()), "module-name must be " + moduleName);
        check(entryClass.getName().equals(manifest.node("entry-class").getString()),
                "entry-class must be " + entryClass.getName());
        check(TickersPlugin.class.getName().equals(manifest.node("expected-plugin-class").getString()),
                "expected-plugin-class must be " + TickersPlugin.class.getName());
        check(manifest.node("reloadable").getBoolean() == reloadable, "reloadable must be " + reloadable);
        check(Modifier.isFinal(entryClass.getModifiers()) && Modifier.isPublic(entryClass.getModifiers()),
                "the entry class must be public and final");
        try {
            check(Modifier.isPublic(entryClass.getConstructor().getModifiers()),
                    "the entry class needs a public no-argument constructor");
        } catch (NoSuchMethodException ex) {
            throw new AssertionError("the entry class needs a public no-argument constructor", ex);
        }
    }

    private static @NotNull ConfigurationNode read(@NotNull Class<?> anchor) {
        try (InputStream stream = anchor.getResourceAsStream("/module-manifest.yml")) {
            if (stream == null) {
                throw new AssertionError("module-manifest.yml is not at the root of the module's resources");
            }
            BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8));
            return YamlConfigurationLoader.builder().source(() -> reader).build().load();
        } catch (IOException ex) {
            throw new AssertionError("module-manifest.yml could not be read", ex);
        }
    }

    private static void check(boolean holds, @NotNull String problem) {
        if (!holds) {
            throw new AssertionError(problem);
        }
    }
}
