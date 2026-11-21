plugins {
    id("tickers-module")
}

dependencies {
    // Gson is provided by the server; the module only parses a rate-limit reply with it.
    compileOnly(libs.gson)
    testImplementation(libs.gson)
}
