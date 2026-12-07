plugins {
    kotlin("jvm") version "2.1.21"
    id("org.jetbrains.kotlin.plugin.compose") version "2.1.21"
    id("org.jetbrains.compose") version "1.8.2"
}
repositories { google(); mavenCentral() }
kotlin {
    jvmToolchain(21)
    sourceSets.named("test") {
        kotlin.srcDir("../../tests")
        kotlin.include("Compose*Smoke.kt", "DesktopReaderTransferTest.kt")
    }
    sourceSets.named("main") {
        kotlin.srcDir("../suwayomi")
        kotlin.srcDir("../cli")
        kotlin.srcDir("../storage")
        kotlin.srcDir("../ui")
        kotlin.srcDir("../../overlay/app/src/main/java/dev/nooir/bridge")
        kotlin.srcDir("../../overlay/app/src/main/java/dev/nooir/mangabridge")
        kotlin.include("ComposePortableInstall.kt", "ComposeUpdateDownload.kt", "ComposeWindowsUpdates.kt", "ComposeUpdateDialog.kt", "DesktopWindowsUpdates.kt", "Main.kt", "ComposeExport.kt", "ComposeConversionSettings.kt", "ComposeMangaPreferences.kt", "ComposeDeviceChoice.kt", "ComposeLiveSample.kt", "ComposeDownloads.kt", "SessionConversions.kt", "DesktopConversionSettingsStore.kt", "ComposeBackup.kt", "ComposeExtensions.kt", "ComposeBackend.kt", "OperationGuard.kt", "ComposeConverter.kt", "ComposeUniversalHub.kt", "ComposeQueue.kt", "ComposeWeb.kt", "ComposeTransfer.kt", "DesktopReaderTransfer.kt", "DesktopWebExportSession.kt", "DesktopWebProjects.kt", "DesktopWebCover.kt", "DesktopWebImageAdapters.kt",
            "NooirCoverCollageLayout.kt", "NooirWebImageProfile.kt", "NooirWebChapterPlan.kt", "NooirWebChapterIdentity.kt", "NooirWebChapterUpdates.kt", "NooirWebArticle.kt", "NooirWebNovel.kt", "NooirWebPageBook.kt", "NooirWebChapterDiscovery.kt", "NooirWebTocPagination.kt", "NooirWebExtractRules.kt", "NooirWebFetchPolicy.kt", "NooirWebImageCandidates.kt", "NooirWebImageSignature.kt", "NooirWebReadability.kt", "NooirWattpadPublic.kt", "DesktopConversionQueue.kt", "DesktopPdfImport.kt", "DesktopTextEpubImport.kt", "DesktopImageEpubImport.kt", "NooirEpubBook.kt", "DesktopDataHome.kt", "OfficialSuwayomiCache.kt", "SuwayomiProcessManager.kt", "DesktopBackupInspector.kt", "DesktopBackupTransport.kt", "DesktopBackupExtensions.kt", "DesktopLegacyRepoIndex.kt", "SuwayomiClient.kt", "MiniJson.kt", "SuwayomiToNooir.kt",
            "NooirDesktopCli.kt", "XtcCodec.kt", "XtcBookPreview.kt", "ExportFormats.kt", "NooirDeviceProfiles.kt",
            "BookArchiveWriter.kt", "Epub2Writer.kt", "GrayscaleConverter.kt", "GrayscalePng.kt", "SmartArchiveCompression.kt", "SmartArchiveEncoder.kt", "PngLosslessRepack.kt", "NaturalPageOrder.kt",
            "PageSlicePlanner.kt", "PanelContextPeek.kt", "PanelDetectionCore.kt", "PanelViewportPlanner.kt",
            "PanelAutoFit.kt", "PanelWhitespaceCrop.kt", "PanelSafeSlicePlanner.kt", "PanelReadableSliceRefiner.kt",
            "XteinkTransferPolicy.kt", "ReflowEpubWriter.kt", "NooirEpubCssRules.kt", "MangaConversionSettingsCore.kt")
    }
}
dependencies {
    implementation(compose.desktop.currentOs)
    implementation(compose.material3)
    implementation("org.jsoup:jsoup:1.21.2")
    implementation("org.json:json:20250517")
    implementation("org.apache.pdfbox:pdfbox-app:3.0.8")
    runtimeOnly("com.twelvemonkeys.imageio:imageio-webp:3.15.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-swing:1.10.2")
}
compose.desktop {
    application {
        mainClass = "dev.nooir.desktop.compose.MainKt"
        nativeDistributions {
            packageName = "MihonNooir-Compose-Preview"
            packageVersion = rootProject.file("../windows-version.txt").readText().trim().also { version ->
                require(version.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) { "Invalid Windows package version" }
                require(version == rootProject.file("../../config/version.txt").readText().trim()) { "Android and Windows release versions must match" }
            }
            description = "Nooir Hub desktop preview"
            vendor = "Nooir Hub"
            includeAllModules = true
            windows {
                iconFile.set(project.file("branding/nooir-hub.ico"))
            }
        }
    }
}

tasks.register<JavaExec>("qaExport") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeExportSmokeKt")
    args(providers.gradleProperty("qaOutput").orElse("").get())
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaBackup") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeBackupSmokeKt")
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaCatalogInstall") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeCatalogInstallSmokeKt")
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaLocalConverter") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeLocalConverterSmokeKt")
    args(providers.gradleProperty("qaOutput").orElse("").get())
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaReaderTransfer") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.ui.DesktopReaderTransferTestKt")
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaPosition") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposePositionSmokeKt")
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaLiveSample") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeLiveSampleSmokeKt")
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaSessionConversions") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeSessionConversionsSmokeKt")
    systemProperty("java.awt.headless", "true")
}

tasks.register<JavaExec>("qaComposeWebProjects") {
    dependsOn("testClasses")
    classpath=sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeWebProjectsSmokeKt")
    systemProperty("java.awt.headless","true")
}

// The isolated candidate's hash is a build input, not a runtime trust override.
// Always regenerate a resource (including official-only) to prevent stale pins.
val qaBackendPin = providers.gradleProperty("nooirQaBackendSha256").orElse("official-only")
val qaBackendPinFile = layout.buildDirectory.file("generated/nooir-backend/nooir-qa-backend.sha256")
val generateQaBackendPin = tasks.register("generateQaBackendPin") {
    inputs.property("nooirQaBackendSha256", qaBackendPin)
    outputs.file(qaBackendPinFile)
    doLast {
        val value = qaBackendPin.get()
        require(value == "official-only" || value.matches(Regex("[0-9a-f]{64}"))) {
            "Invalid isolated QA backend build pin"
        }
        val output = qaBackendPinFile.get().asFile
        output.parentFile.mkdirs()
        output.writeText(value, Charsets.US_ASCII)
    }
}

// A release points to its own immutable version tag; an isolated QA build
// explicitly points to the exact tested source commit, not a movable branch.
val guideRef = providers.gradleProperty("nooirGuideRef").orElse(
    providers.provider { "v" + rootProject.file("../../config/version.txt").readText().trim() })
val guideRefFile = layout.buildDirectory.file("generated/nooir-guide/nooir-guide-ref.txt")
val generateGuideRef = tasks.register("generateGuideRef") {
    inputs.property("nooirGuideRef", guideRef)
    outputs.file(guideRefFile)
    doLast {
        val value = guideRef.get()
        require(value.matches(Regex("v[0-9]+[.][0-9]+[.][0-9]+")) || value.matches(Regex("[0-9a-f]{40}"))) {
            "Invalid documentation ref"
        }
        val output = guideRefFile.get().asFile
        output.parentFile.mkdirs()
        output.writeText(value, Charsets.US_ASCII)
    }
}

// Display the shared Android baseline without changing either platform's release version.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    dependsOn(generateQaBackendPin,generateGuideRef)
    from(guideRefFile)
    from(qaBackendPinFile)
    from(rootProject.file("../../config/version.txt")) {
        rename { "nooir-android-baseline.txt" }
    }
}


tasks.register<JavaExec>("qaUpdateSelection") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeUpdateSmokeKt")
}


tasks.register<JavaExec>("qaPackagedUpdate") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposePackagedUpdateSmokeKt")
    args(listOf("qaArchive", "qaSha", "qaDestination", "qaOldMarker").map { providers.gradleProperty(it).orElse("").get() })
}


tasks.register<JavaExec>("qaBackendCacheImport") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeBackendCacheSmokeKt")
    args(providers.gradleProperty("qaBackendJar").orElse("").get())
    systemProperty("java.awt.headless", "true")
}


tasks.register<JavaExec>("qaBackendIsolation") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeBackendIsolationSmokeKt")
    systemProperty("java.awt.headless", "true")
}
