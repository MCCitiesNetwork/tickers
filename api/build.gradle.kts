plugins {
    `java-library`
    id("tickers-conventions")
    id("tickers-publish")
}

// The api's events extend Bukkit's Event, so this module cannot avoid Paper types.
dependencies {
    compileOnlyApi(libs.paper.api)
    testImplementation(libs.paper.api)
}

publishing {
    publications {
        create<MavenPublication>("maven") {
            // Prefixed: a bare "api" would claim a generic coordinate in a shared repository.
            artifactId = "tickers-api"
            from(components["java"])
            pom {
                name.set("Tickers API")
                description.set("The ticket model and Bukkit events of the Tickers plugin")
            }
        }
    }
}
