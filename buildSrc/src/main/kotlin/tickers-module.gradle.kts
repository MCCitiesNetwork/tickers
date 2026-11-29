plugins {
    `java-library`
    id("tickers-conventions")
    // A module's own classes extend the plugin's shaded libraries, so every module relocates
    // exactly as the plugin does and ships its shadow jar.
    id("tickers-shared-relocation")
}

val libs = extensions.getByType<VersionCatalogsExtension>().named("libs")

// Each module's jar is tickers-<module>-<version>.jar.
base {
    archivesName = "tickers-${project.name}"
}

dependencies {
    // Everything the plugin ships is used through the plugin's class loader, never bundled.
    compileOnly(project(":paper"))
    compileOnly(libs.findLibrary("paper-api").get())
    compileOnly(libs.findLibrary("plugin-infrastructure").get())
    compileOnly(libs.findLibrary("configurate-yaml").get())
    testImplementation(project(":paper"))
    testImplementation(testFixtures(project(":paper")))
    testImplementation(libs.findLibrary("paper-api").get())
    testImplementation(libs.findLibrary("plugin-infrastructure").get())
    testImplementation(libs.findLibrary("configurate-yaml").get())
}

// The plugin consumes this configuration to install module jars into the run directory.
val moduleJar: Configuration by configurations.creating {
    isCanBeConsumed = true
    isCanBeResolved = false
}

artifacts {
    add(moduleJar.name, tasks.named<Jar>("shadowJar"))
}

tasks {
    named("build") {
        dependsOn(named("shadowJar"))
    }

    // The shadow jar takes the plain name: the thin jar names classes that do not exist at runtime.
    named<Jar>("jar") {
        archiveClassifier = "unshaded"
    }

    named<com.github.jengelman.gradle.plugins.shadow.tasks.ShadowJar>("shadowJar") {
        archiveClassifier = ""
    }
}
