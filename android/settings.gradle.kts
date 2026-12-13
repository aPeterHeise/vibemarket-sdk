pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

rootProject.name = "vibemarket"
include("java-sdk")
project(":java-sdk").projectDir = file("../java")
