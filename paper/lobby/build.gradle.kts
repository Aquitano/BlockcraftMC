plugins {
    id("blockcraft.paper-plugin")
}

dependencies {
    compileOnly(project(":paper:api"))
    compileOnly(libs.luckperms.api)
    testImplementation(libs.hikaricp)
    testImplementation(testFixtures(project(":common")))
}
