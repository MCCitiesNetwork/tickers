plugins {
    id("tickers-module")
}

dependencies {
    // Namebook provides its own classes at runtime.
    compileOnly(libs.namebook.api)
    testImplementation(libs.namebook.api)
}
