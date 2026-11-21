plugins {
    id("tickers-module")
}

dependencies {
    // CarbonChat provides its own classes at runtime.
    compileOnly(libs.carbonchat.api)
}
