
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
        project.findProperty("fcOnly")?.let { extraJvmArgs.add("-Dfiskcompanions.selftest.only=$it") }
        project.findProperty("fcTrace")?.let { extraJvmArgs.add("-Dfiskcompanions.trace=$it") }
        if (project.hasProperty("fcGallery")) extraJvmArgs.add("-Dfiskcompanions.gallery=true")
        if (project.hasProperty("fcDimOnly")) extraJvmArgs.add("-Dfiskcompanions.selftest.dimonly=true")
        if (project.hasProperty("fcAirTest")) extraJvmArgs.add("-Dfiskcompanions.airtest=true")
        project.findProperty("fcAirOnly")?.let { extraJvmArgs.add("-Dfiskcompanions.airtest.only=$it") }
        if (project.hasProperty("fcSettingsTest")) extraJvmArgs.add("-Dfiskcompanions.settingstest=true")
        if (project.hasProperty("fcWebTest")) extraJvmArgs.add("-Dfiskcompanions.webtest=true")
        project.findProperty("fcWebOnly")?.let { extraJvmArgs.add("-Dfiskcompanions.webtest.only=$it") }
        project.findProperty("fcWebRepeat")?.let { extraJvmArgs.add("-Dfiskcompanions.webtest.repeat=$it") }
        if (project.hasProperty("fcSpeedShow")) extraJvmArgs.add("-Dfiskcompanions.speedshow=true")
        if (project.hasProperty("fcNoSuitUp")) extraJvmArgs.add("-Dfiskcompanions.nosuitup=true")
    }
}
