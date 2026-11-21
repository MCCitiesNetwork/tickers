plugins {
    id("com.gradleup.shadow")
}

// Every package the plugin shades is relocated here and nowhere else, so another plugin shipping
// a different version cannot clash. Feature modules apply this same convention, so their
// references land where the plugin put the classes.
val prefix = "com.minecraftcitiesnetwork.tickers.libraries"

tasks.named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
    listOf(
        "com.minecraftcitiesnetwork.pluginInfrastructure",
        "org.spongepowered",
        "io.leangen.geantyref",
        "org.yaml",
        "org.apache.ibatis",
        "org.mariadb.jdbc",
        "redis.clients",
        "org.apache.commons.pool2",
        "org.json",
    ).forEach {
        relocate(it, "$prefix.$it")
    }
}
