plugins {
    id("blockcraft.velocity-plugin")
}

dependencies {
    implementation(project(":common"))
    implementation(project(":client-protocol"))
    implementation(libs.hikaricp)
    implementation(libs.postgresql)
    compileOnly(libs.luckperms.api)
    testImplementation(testFixtures(project(":common")))
}

tasks.shadowJar {
    relocate("com.zaxxer.hikari", "me.blockcraft.libs.hikari")
}

tasks.test {
    val split = project(":resourcepack").layout.buildDirectory.dir("split")
    dependsOn(":resourcepack:packSplit")
    inputs.files(split.map { directory ->
        listOf("base", "language-de", "language-en").map { directory.file("blockcraft-$it.zip") }
    })
    systemProperty("blockcraft.test.pack-directory", split.get().asFile.absolutePath)
    inputs.file(rootProject.file("dev/verify/proxy-starwars-overrides.yml")).withPathSensitivity(PathSensitivity.RELATIVE)
}
