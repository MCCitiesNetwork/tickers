package com.minecraftcitiesnetwork.tickers.namebook;

import com.minecraftcitiesnetwork.tickers.ModuleManifests;
import org.junit.jupiter.api.Test;

class ManifestTest {

    @Test
    void theManifestUsesKebabCaseKeysAndTheHostClass() {
        ModuleManifests.assertValid(ManifestTest.class, "namebook", NamebookModule.class, false);
    }
}
