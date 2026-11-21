plugins {
    id("tickers-module")
}

repositories {
    maven {
        name = "codemc"
        url = uri("https://repo.codemc.io/repository/maven-releases/")
    }
}

dependencies {
    // packetevents provides its own classes at runtime.
    compileOnly(libs.packetevents.api)
}
