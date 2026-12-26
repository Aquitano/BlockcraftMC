plugins {
    id("blockcraft.java-conventions")
    alias(libs.plugins.fabric.loom)
}

base.archivesName = "blockcraft-client"

loom {
    accessWidenerPath = file("src/main/resources/blockcraft.classtweaker")
}

dependencies {
    minecraft(libs.minecraft)
    implementation(libs.fabric.loader)
    implementation(libs.fabric.api)
    implementation(project(":client-protocol"))
}

tasks.processResources {
    val props = mapOf("version" to project.version, "minecraft" to libs.versions.minecraft.get(),
            "loader" to libs.versions.fabric.loader.get(), "fabricApi" to libs.versions.fabric.api.get().substringBefore('+'))
    inputs.properties(props)
    filesMatching("fabric.mod.json") {
        expand(props)
    }
}

// Players install one jar, so the protocol the mod shares with the server travels inside it.
tasks.jar {
    from(project(":client-protocol").sourceSets.main.map { it.output })
}
