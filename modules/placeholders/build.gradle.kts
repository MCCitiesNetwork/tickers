plugins {
    id("tickers-module")
}

repositories {
    maven {
        name = "placeholderapi"
        url = uri("https://repo.extendedclip.com/content/repositories/placeholderapi/")
    }
}

dependencies {
    // PlaceholderAPI provides its own classes at runtime.
    compileOnly(libs.placeholderapi)
}
