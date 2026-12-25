
plugins {
    id("com.gtnewhorizons.gtnhconvention")
}

// Fisk's Heroes' ASM transformer leaves vanilla methods without stack-map frames; Java 8 rejects them in dev runs.
// Temurin ships no arm64 Java 8 for macOS, and an x86_64 JVM can't load the arm64 LWJGL natives; run on Azul Zulu 8.
val runLauncher = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(8))
    vendor.set(JvmVendorSpec.AZUL)
}
tasks.withType<com.gtnewhorizons.retrofuturagradle.minecraft.RunMinecraftTask>().configureEach {
    extraJvmArgs.add("-noverify")
    javaLauncher.set(runLauncher)
    if (project.hasProperty("fcSelftest")) {
        extraJvmArgs.add("-Dfiskcompanions.selftest=true")
        // Fisk's script compiler stalls every launch for 50 s; see FastScriptsTransformer. Test launches only.
        extraJvmArgs.add("-Dfml.coreMods.load=com.dchebakov.fiskcompanions.debug.asm.FastScriptsPlugin")
        // -PfcSuites=menus,arena:1/2 or one of the older flags; default: all suites.
        val suites = project.findProperty("fcSuites")?.toString() ?: mapOf(
            "fcDimOnly" to "dimensions", "fcBehaviourOnly" to "arena", "fcRosterTest" to "roster",
            "fcSettingsTest" to "settings", "fcAirTest" to "air", "fcWebTest" to "web", "fcSpeedShow" to "speedshow"
        ).filterKeys { project.hasProperty(it) }.values.joinToString(",").ifEmpty { null }
        suites?.let { extraJvmArgs.add("-Dfiskcompanions.suites=$it") }
        project.findProperty("fcOnly")?.let { extraJvmArgs.add("-Dfiskcompanions.selftest.only=$it") }
        if (project.hasProperty("fcCombat")) extraJvmArgs.add("-Dfiskcompanions.combatdebug=true")
        project.findProperty("fcTrace")?.let { extraJvmArgs.add("-Dfiskcompanions.trace=$it") }
        if (project.hasProperty("fcGallery")) extraJvmArgs.add("-Dfiskcompanions.gallery=true")
        project.findProperty("fcAirOnly")?.let { extraJvmArgs.add("-Dfiskcompanions.airtest.only=$it") }
        project.findProperty("fcWebOnly")?.let { extraJvmArgs.add("-Dfiskcompanions.webtest.only=$it") }
        project.findProperty("fcWebRepeat")?.let { extraJvmArgs.add("-Dfiskcompanions.webtest.repeat=$it") }
        if (project.hasProperty("fcNoSuitUp")) extraJvmArgs.add("-Dfiskcompanions.nosuitup=true")
    }
}

// tools/run-tests.sh: writes the client's command line (one argument per line) instead of running it, so the script can
// start several clients at once.
if (project.hasProperty("fcCommandFile")) {
    tasks.named<com.gtnewhorizons.retrofuturagradle.minecraft.RunMinecraftTask>("runClient") {
        val out = file(project.property("fcCommandFile").toString())
        doFirst {
            val command = listOf(javaLauncher.get().executablePath.asFile.path) + allJvmArgs + calculateJvmArgs() +
                listOf("-cp", classpath.asPath, mainClass.get()) + calculateArgs()
            out.writeText(command.joinToString("\n"))
            throw StopExecutionException()
        }
    }
}
