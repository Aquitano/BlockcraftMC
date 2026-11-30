plugins {
    id("blockcraft.velocity-plugin")
}

dependencies {
    implementation(project(":common"))
    implementation(libs.hikaricp)
    implementation(libs.mariadb.client)
    compileOnly(libs.luckperms.api)
}

tasks.shadowJar {
    relocate("com.zaxxer.hikari", "me.blockcraft.libs.hikari")
}

tasks.test {
    inputs.file(rootProject.file("dev/verify/proxy-starwars-overrides.yml")).withPathSensitivity(PathSensitivity.RELATIVE)
}
