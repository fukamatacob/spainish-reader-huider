pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "integration-00-vertical-slice"
include(":app")
include(":core")
include(":llm")
include(":secure")

include(":web")
