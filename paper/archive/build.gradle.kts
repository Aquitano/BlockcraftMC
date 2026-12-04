plugins {
    id("blockcraft.paper-plugin")
}

dependencies {
    compileOnly(project(":paper:api"))
    testImplementation(testFixtures(project(":common")))
}

tasks.test {
    inputs.files(rootProject.fileTree("worlds/archive-exhibits") { include("*/exhibit.yml") })
}
