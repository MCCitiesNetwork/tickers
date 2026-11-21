plugins {
    `java-library`
    id("tickers-conventions")
}

// The api's events extend Bukkit's Event, so this module cannot avoid Paper types.
dependencies {
    compileOnlyApi(libs.paper.api)
    testImplementation(libs.paper.api)
}
