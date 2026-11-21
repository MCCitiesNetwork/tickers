plugins {
    id("tickers-module")
}

repositories {
    maven {
        name = "placeholderapi"
        url = uri("https://repo.extendedclip.com/releases/")
    }
}

dependencies {
    // PlaceholderAPI provides its own classes at runtime.
    compileOnly(libs.placeholderapi)
}
