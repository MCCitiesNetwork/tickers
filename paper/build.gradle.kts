plugins {
    `java-library`
    id("tickers-conventions")
    id("com.gradleup.shadow")
    id("tickers-shared-relocation")
    alias(libs.plugins.run.paper)
}

// The distributable is tickers-paper-<version>.jar.
base {
    archivesName = "tickers-paper"
}

dependencies {
    api(projects.api)
    compileOnly(libs.paper.api)
    implementation(libs.plugin.infrastructure)
    implementation(libs.configurate.yaml)
    implementation(libs.mybatis)
    implementation(libs.mariadb)
    implementation(libs.jedis)
    // compileOnly is not on the test runtime classpath; a test touching Adventure or Bukkit
    // types fails at discovery without this.
    testImplementation(libs.paper.api)
    testImplementation(libs.testcontainers)
    testImplementation(libs.testcontainers.mariadb)
    testImplementation(libs.testcontainers.junit)
}

tasks {
    build {
        dependsOn(shadowJar)
    }

    // The shaded jar takes the plain name, so the thin jar moves out of the way.
    jar {
        archiveClassifier = "unshaded"
    }

    shadowJar {
        archiveClassifier = ""
        // Relocations live in tickers-shared-relocation.
        mergeServiceFiles()
        dependencies {
            // Paper already provides these, and a second copy on the plugin's classpath would
            // shadow the server's: net.kyori:option (pulled in by Configurate), and Gson and
            // SLF4J (pulled in by Jedis).
            exclude(dependency("net.kyori:.*"))
            exclude(dependency("com.google.code.gson:.*"))
            exclude(dependency("com.google.errorprone:.*"))
            exclude(dependency("org.slf4j:.*"))
        }
    }

    processResources {
        val projectVersion = version
        // Declared as an input so a version change re-expands the descriptor.
        inputs.property("version", projectVersion)
        filesMatching("paper-plugin.yml") {
            expand("version" to projectVersion)
        }
    }

    runServer {
        minecraftVersion(libs.versions.minecraft.get())
    }
}
