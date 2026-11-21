plugins {
    id("tickers-module")
}

dependencies {
    // player-notifications provides its own classes at runtime.
    compileOnly(libs.player.notifications.api)
    testImplementation(libs.player.notifications.api)
}
