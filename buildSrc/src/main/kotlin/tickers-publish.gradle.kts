// Publishes a module to the network's Maven repository. Only modules other plugins compile
// against apply it: the api, never the plugin jar.
plugins {
    `java-library`
    `maven-publish`
}

java {
    withSourcesJar()
}

publishing {
    repositories {
        maven {
            // The deploy workflow passes the full URL, including /snapshots or /releases. The
            // default cannot resolve, so a publish without it fails instead of going astray.
            name = "deploy"
            url = uri(providers.gradleProperty("deployUrl").getOrElse("https://example.invalid"))
            credentials {
                username = providers.gradleProperty("deployUsername").orNull
                password = providers.gradleProperty("deployPassword").orNull
            }
        }
    }
    afterEvaluate {
        publications.withType<MavenPublication> {
            pom {
                url.set("https://github.com/MCCitiesNetwork/tickers")
                developers {
                    developer {
                        id.set("Technofied")
                        name.set("Technofied")
                    }
                }
                scm {
                    connection.set("scm:git:git://github.com/MCCitiesNetwork/tickers.git")
                    developerConnection.set("scm:git:ssh://github.com/MCCitiesNetwork/tickers.git")
                    url.set("https://github.com/MCCitiesNetwork/tickers")
                }
            }
        }
    }
}
