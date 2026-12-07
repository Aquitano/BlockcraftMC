group = "me.blockcraft"
version = "2.0.0-SNAPSHOT" + providers.environmentVariable("BLOCKCRAFT_BUILD").map { "+$it" }.getOrElse("")

val stageRuntime = tasks.register("stageRuntime") {
    val minecraft = libs.versions.minecraft.get()
    val paper = libs.versions.paper.api.get()
    require(paper.startsWith("$minecraft.build.")) { "Paper API must match the Minecraft server version" }
    val versions = mapOf(
        "VERSION" to minecraft,
        "PAPER_BUILD" to paper.substringAfter(".build.").substringBefore('-'),
        "VELOCITY_VERSION" to libs.versions.velocity.api.get(),
        "VELOCITY_BUILD_ID" to libs.versions.velocity.build.get(),
    )
    val target = layout.buildDirectory.file("runtime/runtime.env")
    inputs.properties(versions)
    outputs.file(target)
    doLast {
        val file = target.get().asFile
        file.parentFile.mkdirs()
        file.writeText(versions.entries.joinToString("\n", postfix = "\n") { (key, value) -> "$key=$value" })
    }
}

// LuckPerms only imports gzipped exports; the dev run tasks place this next to LuckPerms for `/lp import ranks --replace`.
val packRanks = tasks.register("packRanks") {
    val source = layout.projectDirectory.file("luckperms/ranks.json")
    val target = layout.buildDirectory.file("luckperms/ranks.json.gz")
    inputs.file(source)
    outputs.file(target)
    doLast {
        val file = target.get().asFile
        file.parentFile.mkdirs()
        java.util.zip.GZIPOutputStream(file.outputStream()).use { source.asFile.inputStream().copyTo(it) }
    }
}

// Plugins we do not build are staged like our own jars, so no server start depends on a download. Each lists where
// its releases live, then any mirror of the same release that steps in when the first cannot be reached; LuckPerms
// publishes only on its own site.
fun downloadPlugin(name: String, vararg sources: String) = tasks.register("download$name") {
    val target = layout.buildDirectory.file("plugins/${sources.first().substringAfterLast('/')}")
    inputs.property("sources", sources.toList())
    outputs.file(target)
    doLast {
        val file = target.get().asFile
        file.parentFile.mkdirs()
        val failures = mutableListOf<String>()
        for (source in sources) {
            try {
                java.net.URI(source).toURL().openStream().use { input -> file.outputStream().use { input.copyTo(it) } }
                return@doLast
            } catch (e: java.io.IOException) {
                failures += "$source: $e"
            }
        }
        throw GradleException("Could not download $name:\n" + failures.joinToString("\n"))
    }
}

val viaVersion = libs.versions.viaversion.get()
val downloadViaVersion = downloadPlugin(
    "ViaVersion",
    "https://github.com/ViaVersion/ViaVersion/releases/download/$viaVersion/ViaVersion-$viaVersion.jar",
    "https://api.modrinth.com/maven/maven/modrinth/viaversion/$viaVersion/viaversion-$viaVersion.jar",
)
// Modrinth addresses a file by its version id, so a new Grim build changes that id along with `grimac`.
val downloadGrimAC = downloadPlugin(
    "GrimAC",
    "https://cdn.modrinth.com/data/LJNGWSvH/versions/ffdTOsfX/grimac-bukkit-${libs.versions.grimac.get()}.jar",
)
val downloadBetterModel = downloadPlugin(
    "BetterModel",
    "https://github.com/toxicity188/BetterModel/releases/download/${libs.versions.bettermodel.get()}/bettermodel-${libs.versions.bettermodel.get()}-paper.jar",
)
val downloadBetonQuest = downloadPlugin(
    "BetonQuest",
    "https://github.com/BetonQuest/BetonQuest/releases/download/v${libs.versions.betonquest.get()}/BetonQuest-${libs.versions.betonquest.get()}.jar",
)
val downloadLuckPermsPaper = downloadPlugin(
    "LuckPermsPaper",
    "https://download.luckperms.net/1669/bukkit/loader/LuckPerms-Bukkit-5.5.82.jar",
)
val downloadLuckPermsVelocity = downloadPlugin(
    "LuckPermsVelocity",
    "https://download.luckperms.net/1669/velocity/LuckPerms-Velocity-5.5.82.jar",
)

// The Paper server the image in docker/paper is built from, for the catalog's version and build, checked against the
// checksum Paper publishes with it.
val downloadPaper = tasks.register("downloadPaper") {
    val minecraft = libs.versions.minecraft.get()
    val build = libs.versions.paper.api.get().substringAfter(".build.").substringBefore('-')
    val target = layout.buildDirectory.dir("paper-server")
    inputs.property("version", "$minecraft $build")
    outputs.dir(target)
    doLast {
        val api = java.net.URI("https://fill.papermc.io/v3/projects/paper/versions/$minecraft/builds/$build").toURL()
            .openConnection().apply { setRequestProperty("User-Agent", "BlockcraftMC build") }
        val published = groovy.json.JsonSlurper().parse(api.getInputStream()) as Map<*, *>
        val server = (published["downloads"] as Map<*, *>)["server:default"] as Map<*, *>
        val checksum = (server["checksums"] as Map<*, *>)["sha256"] as String
        val directory = target.get().asFile
        directory.mkdirs()
        val jar = directory.resolve("paper.jar")
        java.net.URI(server["url"] as String).toURL().openStream().use { input -> jar.outputStream().use { input.copyTo(it) } }
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(jar.readBytes()).joinToString("") { "%02x".format(it) }
        if (digest != checksum) {
            jar.delete()
            throw GradleException("Paper $minecraft build $build does not match its published checksum")
        }
        directory.resolve("version").writeText("$minecraft $build\n")
    }
}

// Lays out build/docker for docker-compose.yml: build/docker/paper/<module>/<module>.jar (one directory per plugin,
// so a compose service lists the ones it runs, LuckPerms, ViaVersion and GrimAC among them), build/docker/velocity/<module>.jar
// with LuckPerms, ranks.json.gz next to LuckPerms on both sides, Grim's punishments.yml and config.yml in its data
// directory, the resource pack in the proxy plugin's data directory, build/docker/paper-server with the Paper jar the
// image is built from, and build/docker/waker/waker.jar for the on-demand waker.
val nexoJar = providers.gradleProperty("nexoJar").orElse(providers.environmentVariable("BLOCKCRAFT_NEXO_JAR"))
    .filter { it.isNotBlank() }
val stageNexo = tasks.register<Sync>("stageNexo") {
    from("nexo") { into("Nexo") }
    from("resourcepack/src/assets/blockcraft") {
        include("models/item/props/**", "items/props/**", "textures/item/props/**",
            "models/item/sternenfront/objectives/**", "items/sternenfront/objectives/**", "textures/item/sternenfront/objectives/**",
            "models/item/sternenfront/kits/**", "items/sternenfront/kits/**", "textures/item/sternenfront/kits/**")
        into("Nexo/pack/assets/blockcraft")
    }
    if (nexoJar.isPresent) {
        val source = file(nexoJar.get())
        inputs.file(source)
        doFirst { require(source.isFile) { "The licensed Nexo jar does not exist: $source" } }
        from(source) { rename { "Nexo.jar" } }
    }
    into(layout.buildDirectory.dir("nexo"))
}

val stageDirectory = providers.gradleProperty("stageDirectory").map { file(it) }
    .getOrElse(layout.buildDirectory.dir("docker").get().asFile)

tasks.register<Sync>("stagePlugins") {
    from(stageNexo) { into("paper/nexo") }
    from(stageRuntime)
    from(downloadPaper) { into("paper-server") }
    project(":paper").subprojects.forEach { plugin ->
        from(plugin.tasks.named("shadowJar")) {
            into("paper/${plugin.name}")
            rename { "${plugin.name}.jar" }
        }
    }
    project(":velocity").subprojects.forEach { plugin ->
        from(plugin.tasks.named("shadowJar")) {
            into("velocity")
            rename { "${plugin.name}.jar" }
        }
    }
    from(downloadViaVersion) {
        into("paper/viaversion")
        rename { "ViaVersion.jar" }
    }
    from(downloadGrimAC) {
        into("paper/grimac")
        rename { "GrimAC.jar" }
    }
    from("grim") {
        include("punishments.yml", "config.yml")
        into("paper/grimac/GrimAC")
    }
    from(downloadBetterModel) {
        into("paper/bettermodel")
        rename { "BetterModel.jar" }
    }
    from("resourcepack/bettermodel") {
        include("config.yml")
        into("paper/bettermodel/BetterModel")
    }
    from("resourcepack/bettermodel") {
        include("*.bbmodel")
        into("paper/bettermodel/BetterModel/models")
    }
    from(downloadBetonQuest) {
        into("paper/betonquest")
        rename { "BetonQuest.jar" }
    }
    from("paper/story/betonquest") {
        into("paper/betonquest/BetonQuest")
    }
    from("paper/storyexample/betonquest") {
        into("paper/betonquest/BetonQuest")
    }
    from("paper/story/faststats") {
        into("paper/betonquest/faststats")
    }
    from(downloadLuckPermsPaper) {
        into("paper/luckperms")
        rename { "LuckPerms.jar" }
    }
    from(downloadLuckPermsVelocity) {
        into("velocity")
        rename { "LuckPerms.jar" }
    }
    from(packRanks) {
        into("paper/luckperms/LuckPerms")
    }
    from(packRanks) {
        into("velocity/luckperms")
    }
    from(project(":resourcepack").tasks.named("packSplit")) {
        include("blockcraft-base.zip", "blockcraft-starwars.zip", "blockcraft-language-de.zip", "blockcraft-language-en.zip")
        into("velocity/blockcraft-system")
    }
    from(project(":waker").tasks.named("jar")) {
        into("waker")
        rename { "waker.jar" }
    }
    into(stageDirectory)
}
