plugins {
    id("blockcraft.paper-plugin")
}

dependencies {
    compileOnly(project(":paper:api"))
    testImplementation(testFixtures(project(":common")))
}
