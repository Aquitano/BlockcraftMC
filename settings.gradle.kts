pluginManagement {
    repositories {
        maven("https://maven.fabricmc.net/")
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

rootProject.name = "blockcraft"

include(
    "client",
    "client-protocol",
    "common",
    "paper:api",
    "paper:archive",
    "paper:bedwars",
    "paper:core",
    "paper:cores",
    "paper:duell",
    "paper:emeraldrush",
    "paper:endergames",
    "paper:lobby",
    "paper:knockbackffa",
    "paper:mlgrush",
    "paper:quicksg",
    "paper:reports",
    "paper:replay",
    "paper:skywars",
    "paper:statussigns",
    "paper:sternenfront",
    "paper:starwars",
    "paper:story",
    "paper:storyexample",
    "paper:ttt",
    "paper:zombies",
    "velocity:system",
    "resourcepack",
    "waker",
    "map-import",
)
