plugins {
    id("blockcraft.java-conventions")
    `java-library`
    `java-test-fixtures`
}

val libs = the<VersionCatalogsExtension>().named("libs")

dependencies {
    testRuntimeOnly(libs.findLibrary("postgresql").get())
    testRuntimeOnly(libs.findLibrary("slf4j-api").get())
    testFixturesImplementation(libs.findLibrary("junit").get())
    testFixturesCompileOnly(libs.findLibrary("hikaricp").get())
    testFixturesRuntimeOnly(libs.findLibrary("postgresql").get())
    // Shaded by the Paper and Velocity runtime plugins.
    compileOnly(libs.findLibrary("hikaricp").get())
    compileOnly(libs.findLibrary("postgresql").get())
    compileOnly(libs.findLibrary("checker-qual").get())
    // Both Paper and Velocity ship these on the plugin classpath.
    compileOnly(libs.findLibrary("adventure-minimessage").get())
    compileOnly(libs.findLibrary("adventure-legacy").get())
    compileOnly(libs.findLibrary("adventure-plain").get())
    compileOnly(libs.findLibrary("snakeyaml").get())
    compileOnly(libs.findLibrary("slf4j-api").get())
}

// MessageKeysTest reads every module's sources and bundled messages, so they are inputs of this module's tests.
tasks.test {
    inputs.files(rootProject.fileTree("paper") { include("*/src/main/**") }, rootProject.fileTree("velocity") { include("*/src/main/**") })
}
