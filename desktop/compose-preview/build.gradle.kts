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
        kotlin.include("ComposePortableInstall.kt", "ComposeUpdateDownload.kt", "ComposeWindowsUpdates.kt", "ComposeUpdateDialog.kt", "DesktopWindowsUpdates.kt", "Main.kt", "OnlineChapterNavigation.kt", "OnlineReadingPositionStore.kt", "ComposeExport.kt", "ComposeConversionSettings.kt", "ComposeMangaPreferences.kt", "ComposeDeviceChoice.kt", "ComposeLiveSample.kt", "ComposeDownloads.kt", "SessionProgressPublisher.kt", "SessionConversions.kt", "DesktopConversionSettingsStore.kt", "ComposeBackup.kt", "ComposeExtensions.kt", "SourceWebViewProtocol.kt", "SourceWebViewHandoffState.kt", "ComposeBackend.kt", "ReleaseBackendBundle.kt", "OperationGuard.kt", "ComposeConverter.kt", "ComposeUniversalHub.kt", "ComposeQueue.kt", "ComposeWeb.kt", "ComposeTransfer.kt", "DesktopReaderTransfer.kt", "DesktopWebExportSession.kt", "DesktopWebProjects.kt", "DesktopWebCover.kt", "DesktopWebImageAdapters.kt",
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
val releaseBackendSha = providers.gradleProperty("nooirReleaseBackendSha").orElse("").map {
    require(it.isEmpty() || it.matches(Regex("[a-f0-9]{64}"))) { "Invalid release backend digest" }
    it
}

compose.desktop {
    application {
        mainClass = "dev.nooir.desktop.compose.MainKt"
        nativeDistributions {
            packageName = if (releaseBackendSha.get().isEmpty()) "MihonNooir-Compose-Preview" else "NooirHub"
            packageVersion = rootProject.file("../windows-version.txt").readText().trim().also { version ->
                require(version.matches(Regex("[0-9]+[.][0-9]+[.][0-9]+"))) { "Invalid Windows package version" }
                require(version == rootProject.file("../../config/version.txt").readText().trim()) { "Android and Windows release versions must match" }
            }
            description = if (releaseBackendSha.get().isEmpty()) "Nooir Hub desktop preview" else "Nooir Hub"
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

// Display the shared Android baseline without changing either platform's release version.
tasks.named<org.gradle.language.jvm.tasks.ProcessResources>("processResources") {
    inputs.property("nooirReleaseBackendSha", releaseBackendSha)
    filesMatching("nooir-release-backend.sha256") {
        expand(mapOf("nooirReleaseBackendSha" to releaseBackendSha.get()))
    }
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


tasks.register<JavaExec>("qaSourceWebViewProtocol") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeSourceWebViewSmokeKt")
    systemProperty("java.awt.headless", "true")
}


tasks.register<JavaExec>("qaRealSourceWebView") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeRealSourceWebViewSmokeKt")
    args(providers.gradleProperty("qaBackendJar").orElse("").get())
    systemProperty("java.awt.headless", "false")
}

 tasks.register<JavaExec>("qaOwnerChapterNavigation") {
    dependsOn("testClasses")
    classpath=sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeOwnerChapterNavigationSmokeKt")
    systemProperty("java.awt.headless","true")
}

tasks.register<JavaExec>("qaReleaseBackendBundle") {
    dependsOn("testClasses")
    classpath = sourceSets["test"].runtimeClasspath
    mainClass.set("dev.nooir.desktop.compose.ComposeReleaseBackendBundleSmokeKt")
}
