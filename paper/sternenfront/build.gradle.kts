plugins {
    id("blockcraft.paper-plugin")
}

dependencies {
    compileOnly(project(":paper:api"))
    implementation(project(":client-protocol"))
    compileOnly(libs.bettermodel.api)
    implementation(libs.glowingentities)
    testImplementation(testFixtures(project(":common")))
}

tasks.shadowJar {
    relocate("fr.skytasul", "me.blockcraft.sternenfront.libs.skytasul")
}
