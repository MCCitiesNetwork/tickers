rootProject.name = "tickers-parent"

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

include("api", "paper")
include("modules:namebook")
include("modules:placeholders")
include("modules:webhooks")
include("modules:notifications")
include("modules:chat")
include("modules:fireworks")
