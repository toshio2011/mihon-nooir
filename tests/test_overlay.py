import tempfile, shutil, subprocess, unittest
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]

class TestOverlay(unittest.TestCase):
    def test_integration_anchors(self):
        with tempfile.TemporaryDirectory() as temp:
            root=Path(temp); app=root/'app'; app.mkdir()
            (app/'build.gradle.kts').write_text('    namespace = "eu.kanade.tachiyomi"\napplicationId = "app.mihon"\nversionCode = 39\nversionName = "0.21.3"\ndependencies {\n    testImplementation(libs.bundles.test)\n}\n')
            (app/'proguard-rules.pro').write_text('# existing Mihon R8 rules\n')
            manga=root/'app/src/main/java/eu/kanade/tachiyomi/ui/manga'
            manga.mkdir(parents=True)
            (manga/'MangaViewModel.kt').write_text('import android.content.Context\nimport eu.kanade.tachiyomi.data.download.DownloadManager\n    private val downloadManager: DownloadManager,\n    val snackbarHostState: SnackbarHostState = SnackbarHostState()\n')
            (manga/'MangaScreen.kt').write_text('import androidx.compose.foundation.layout.systemBarsPadding\n        MangaScreen(\n            state = successState,\n            onDownloadActionClicked = viewModel::runDownloadAction.takeIf { !successState.source.isLocalOrStub() },\n            onInvertSelection = viewModel::invertSelection,\n        )')
            presentation = root/'app/src/main/java/eu/kanade/presentation/manga'
            presentation.mkdir(parents=True)
            (presentation/'MangaScreen.kt').write_text(
                "    onDownloadActionClicked: ((DownloadAction) -> Unit)?,\n" * 3 +
                "            onDownloadActionClicked = onDownloadActionClicked,\n" * 2 +
                "                onClickDownload = onDownloadActionClicked,\n" * 2
            )
            components = presentation/'components'
            components.mkdir(parents=True)
            (components/'MangaToolbar.kt').write_text(
                "import mihon.icons.materialsymbols.rounded.SelectAll\n"
                "    onClickDownload: ((DownloadAction) -> Unit)?,\n"
                "                    add(\n"
                "                        AppBar.Action(\n"
                "                            title = stringResource(MR.strings.action_filter),\n"
                "                        return@buildList\n"
            )
            strings = root/'i18n/src/commonMain/moko-resources/base'
            strings.mkdir(parents=True)
            (strings/'strings.xml').write_text('<string name="app_name" translatable="false">Mihon</string>')
            moretab = root/'app/src/main/java/eu/kanade/tachiyomi/ui/more'
            moretab.mkdir(parents=True)
            (moretab/'MoreTab.kt').write_text(
                "import eu.kanade.presentation.more.MoreScreen\n"
                "        MoreScreen(\n"
                "            onClickDownloadQueue = { navigator.push(DownloadQueueScreen) },\n"
            )
            morescreen = root/'app/src/main/java/eu/kanade/presentation/more'
            morescreen.mkdir(parents=True)
            (morescreen/'LogoHeader.kt').write_text("import androidx.compose.material3.MaterialTheme\n    tint = MaterialTheme.colorScheme.onSurface,\n")
            (morescreen/'MoreScreen.kt').write_text(
                "    onClickDownloadQueue: () -> Unit,\n"
                "            item {\n"
                "                val downloadQueueState = downloadQueueStateProvider()\n"
            )
            graph = root/'app/src/main/java/mihon/app/di'
            graph.mkdir(parents=True)
            (graph/'AppGraph.kt').write_text(
                "import eu.kanade.tachiyomi.data.download.DownloadWorker\n"
                "    fun inject(downloadWorker: DownloadWorker)\n"
            )
            updater = root/'app/src/main/java/eu/kanade/tachiyomi/data/updater'
            updater.mkdir(parents=True)
            (updater/'AppUpdateChecker.kt').write_text('"mihonapp/mihon-preview"\n"mihonapp/mihon"\n')
            releases = root/'data/src/main/java/tachiyomi/data/release'
            releases.mkdir(parents=True)
            (releases/'ReleaseServiceImpl.kt').write_text(
                '    private fun getDownloadLink(release: GithubRelease, isFoss: Boolean): String? {\n'
                '        val map = release.assets.associate { asset ->\n'
                '            BUILD_TYPES.find { "-$it" in asset.name } to asset.downloadLink\n'
                '        }\n'
                '\n'
                '        return if (!isFoss) {\n'
                '            map[Build.SUPPORTED_ABIS[0]] ?: map[null]\n'
                '        } else {\n'
                '            map[FOSS]\n'
                '        }\n'
                '    }\n'
                '\n'
                '        private const val FOSS = "foss"\n'
                '        private val BUILD_TYPES = listOf(FOSS, "arm64-v8a", "armeabi-v7a", "x86_64", "x86")\n'
                '\n'
            )
            (moretab/'NewUpdateScreen.kt').write_text("""            onAcceptUpdate = {
                when (state.stage) {
                    NewUpdateScreenModel.Stage.Available, NewUpdateScreenModel.Stage.Failed -> viewModel.startDownload()
                    NewUpdateScreenModel.Stage.Downloaded -> viewModel.installUpdate()
                    else -> Unit
                }
            },
""")
            (moretab/'NewUpdateScreenModel.kt').write_text("""import eu.kanade.tachiyomi.extension.util.ExtensionInstaller
import eu.kanade.tachiyomi.util.storage.getUriCompat
    fun installUpdate() {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkFile.getUriCompat(context), ExtensionInstaller.APK_MIME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION
        }
        context.startActivity(intent)
    }
""")
            (morescreen/'NewUpdateScreen.kt').write_text("""NewUpdateScreenModel.Stage.Available -> stringResource(MR.strings.update_check_confirm)
            TextButton(
                onClick = onOpenInBrowser,
""")
            subprocess.run(['python3',str(ROOT/'tools/apply_overlay.py'),str(root)],check=True,text=True)
            gradle_text = (app/'build.gradle.kts').read_text()
            self.assertIn('testBuildType = "foss"', gradle_text)
            self.assertIn('androidTestImplementation(libs.androidx.test.junit)', gradle_text)
            self.assertIn('-keep class androidx.tracing.Trace { *; }',
                          (app/'proguard-rules.pro').read_text())
            rules = (app/'proguard-rules.pro').read_text()
            for java_class in ('MangaConversionOptions', 'AndroidPageSource',
                               'PanelDiagnosticArchive'):
                self.assertIn('-keep class dev.nooir.mangabridge.' + java_class +
                              ' { *; }', rules)
            self.assertIn('-keep class dev.nooir.bridge.QuantizedPage { *; }', rules)
            self.assertTrue((root/'app/src/androidTest/java/dev/nooir/mangabridge/PanelDiagnosticArchiveInstrumentedTest.kt').exists())
            self.assertIn('NooirExportDialog',(manga/'MangaScreen.kt').read_text())
            self.assertIn('nooirSaveQuick', (manga/'MangaScreen.kt').read_text())
            self.assertIn('quickExport', (manga/'MangaViewModel.kt').read_text())
            self.assertIn('NooirMangaExportWorker.enqueue', (manga/'MangaViewModel.kt').read_text())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirMangaExportWorker.kt').exists())
            panel_src = (root/'app/src/main/java/dev/nooir/mangabridge/AndroidPageSource.kt').read_text()
            self.assertIn('PanelWhitespaceCrop.trim(region)', panel_src)
            # Sparse detector rows must carry their original no-split decision
            # through protective padding and optional margin trimming.
            self.assertIn('detectedPanels.map { panel ->', panel_src)
            self.assertIn('if (panel.preserveWhole) panel', panel_src)
            self.assertIn('panel.copy(region = trimDetectedPanel(src, panel.region))', panel_src)
            self.assertIn('PanelSafeSlicePlanner.isSparse(plan.regions[index])', panel_src)
            self.assertIn('if (panels[index].preserveWhole) listOf(fit.region)', panel_src)
            self.assertIn('if (panel.preserveWhole) listOf(panel.region)', panel_src)
            self.assertTrue((root/'app/src/main/java/dev/nooir/bridge/PanelWhitespaceCrop.kt').exists())
            desktop_cli = (ROOT/'desktop/cli/NooirDesktopCli.kt').read_text()
            self.assertIn('PanelWhitespaceCrop.trim(region)', desktop_cli)
            # Windows now carries the same protected sparse-panel state as
            # Android. Ensure trimming and safe slicing both honor that state.
            self.assertRegex(desktop_cli, r'detectedPanels\.map\s*\{\s*if\s*\(it\.preserveWhole\)\s*it\s*else\s*it\.copy\(region\s*=\s*trimDetectedPanel\(src,\s*it\.region\)\)\s*\}')
            self.assertRegex(desktop_cli, r'if\s*\(panels\[index\]\.preserveWhole\)\s*listOf\(fit\.region\)')
            self.assertRegex(desktop_cli, r'if\s*\(panel\.preserveWhole\)\s*listOf\(panel\.region\)')
            self.assertIn('PanelReadableSliceRefiner.refineRows(', desktop_cli)
            self.assertIn('PanelReadableSliceRefiner.refineRows(', panel_src)
            self.assertIn('val enlargeOversizedSplits: Boolean = true', (root/'app/src/main/java/dev/nooir/mangabridge/MangaConversionSettingsCore.kt').read_text())
            self.assertTrue((root/'app/src/main/java/dev/nooir/bridge/PanelSafeSlicePlanner.kt').exists())
            # Diagnostics must be explicitly opted into, kept outside the
            # book/archive output and available through a user-chosen SAF URI.
            debug_src = (root/'app/src/main/java/dev/nooir/mangabridge/PanelDiagnosticArchive.kt').read_text()
            opts_src = (root/'app/src/main/java/dev/nooir/mangabridge/MangaConversionSettingsCore.kt').read_text()
            dialog_src = (root/'app/src/main/java/dev/nooir/mangabridge/NooirExportDialog.kt').read_text()
            exporter_src = (root/'app/src/main/java/dev/nooir/mangabridge/MihonNooirExporter.kt').read_text()
            self.assertIn('val panelDiagnostics: Boolean = false', opts_src)
            self.assertIn('PanelDiagnosticArchive(tempFolder)', exporter_src)
            self.assertIn('diagnostics?.publish(context)', exporter_src)
            self.assertIn('ZipOutputStream(', debug_src)
            self.assertIn('sourceRegionsWithPadding', debug_src)
            self.assertIn('detectorThumbnail', debug_src)
            self.assertIn('outputFrameStartOneBased', debug_src)
            self.assertIn('MAX_ORIGINAL_TOTAL', debug_src)
            self.assertIn('CreateDocument("application/zip")', dialog_src)
            self.assertIn('Save latest panel diagnostics ZIP', dialog_src)
            queue_src = (root/'app/src/main/java/dev/nooir/mangabridge/NooirActivityQueueDialog.kt').read_text()
            self.assertIn('NooirMangaExportWorker.KEY_PANEL_DIAGNOSTICS', queue_src)
            self.assertIn('Panel diagnostics: ', queue_src)
            self.assertIn('options.panelDiagnostics && options.panelMode == "PANEL_BY_PANEL"', exporter_src)

            self.assertIn('PanelSafeSlicePlanner.plan(', panel_src)
            self.assertIn('PanelSafeSlicePlanner.plan(', desktop_cli)
            # Keep the same split/no-cut decision in both platform adapters.
            self.assertIn('options.overlapPercent)', panel_src)
            self.assertIn('options.overlapPercent)', desktop_cli)
            self.assertIn('PanelDetectionCore.detectRows(w, h, gray)', desktop_cli)
            self.assertIn('panels != null && options.panelMode == "ROW_BY_ROW"', panel_src)
            self.assertIn('panels != null && options.panelMode == "ROW_BY_ROW"', desktop_cli)


            self.assertIn('fun inject(nooirMangaExportWorker', (graph/'AppGraph.kt').read_text())
            self.assertIn('dev.nooir.mihon',(app/'build.gradle.kts').read_text())
            version = (ROOT/'config/version.txt').read_text().strip()
            major, minor, patch = map(int, version.split('.'))
            version_code = major * 1_000_000 + minor * 10_000 + patch
            self.assertIn(f'versionName = "{version}"',(app/'build.gradle.kts').read_text())
            self.assertIn(f'versionCode = {version_code}',(app/'build.gradle.kts').read_text())
            self.assertIn('toshio2011/mihon-nooir',(updater/'AppUpdateChecker.kt').read_text())
            release_text = (releases/'ReleaseServiceImpl.kt').read_text()
            self.assertIn('NooirReleaseApkSelector.select(', release_text)
            self.assertIn('Build.SUPPORTED_ABIS.toList()', release_text)
            update_ui_text = (moretab/'NewUpdateScreen.kt').read_text()
            self.assertIn('onAcceptUpdate = { viewModel.installUpdate() }', update_ui_text)
            self.assertNotIn('viewModel.startDownload()', update_ui_text)
            update_model_text = (moretab/'NewUpdateScreenModel.kt').read_text()
            self.assertIn('android.net.Uri.parse(downloadLink)', update_model_text)
            self.assertNotIn('apkFile.getUriCompat(context)', update_model_text)
            presentation_update = (morescreen/'NewUpdateScreen.kt').read_text()
            self.assertIn('Download official APK in browser', presentation_update)
            self.assertIn('do not uninstall MihonNooir', presentation_update)


            self.assertNotIn('map[FOSS]', release_text)
            self.assertTrue((releases/'NooirReleaseApkSelector.kt').exists())

            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/MihonNooirExporter.kt').exists())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirExportDialog.kt').exists())
            profiles = root/'app/src/main/java/dev/nooir/bridge/NooirDeviceProfiles.kt'
            picker = root/'app/src/main/java/dev/nooir/mangabridge/NooirDevicePicker.kt'
            self.assertTrue(profiles.exists())
            self.assertTrue(picker.exists())
            self.assertIn('X4_PRO', profiles.read_text())
            self.assertIn('KINDLE_PW12', profiles.read_text())
            self.assertIn('NooirDevicePicker(', (root/'app/src/main/java/dev/nooir/mangabridge/NooirExportDialog.kt').read_text())
            self.assertIn('NooirDevicePicker(', (root/'app/src/main/java/dev/nooir/mangabridge/AnyFileTransferDialog.kt').read_text())
            self.assertIn('profile.width to profile.height', (root/'app/src/main/java/dev/nooir/mangabridge/MihonNooirExporter.kt').read_text())

            self.assertIn('Quick Export', (root/'app/src/main/java/dev/nooir/mangabridge/NooirExportDialog.kt').read_text())
            self.assertIn('online.getPageList', (root/'app/src/main/java/dev/nooir/mangabridge/MihonNooirExporter.kt').read_text())
            self.assertIn('onClickExport = onExportClicked', (presentation/'MangaScreen.kt').read_text())
            self.assertIn('Export to XTEink', (components/'MangaToolbar.kt').read_text())
            self.assertIn('<string name="app_name" translatable="false">Nooir Hub</string>', (strings/'strings.xml').read_text())
            header = (morescreen/'LogoHeader.kt').read_text()
            self.assertIn("import androidx.compose.ui.graphics.Color\n", header)
            self.assertIn("tint = Color.Unspecified,", header)
            self.assertNotIn("MaterialTheme", header)
            import xml.etree.ElementTree as ET
            for relative in ('main/res/drawable/ic_launcher_foreground.xml', 'main/res/drawable/ic_launcher_background.xml', 'main/res/drawable/ic_launcher_monochrome.xml', 'main/res/drawable/ic_mihon.xml', 'debug/res/drawable/ic_launcher_foreground.xml', 'debug/res/drawable/ic_launcher_background.xml'):
                asset = root/'app/src'/relative
                self.assertEqual(ET.parse(asset).getroot().tag, 'vector')
                self.assertEqual(asset.read_bytes(), (ROOT/'overlay/app/src'/relative).read_bytes())
            # The hub replaces scattered More entries without hiding any tools.
            more_tab_text = (moretab/'MoreTab.kt').read_text()
            more_screen_text = (morescreen/'MoreScreen.kt').read_text()
            hub = (root/'app/src/main/java/dev/nooir/mangabridge/NooirToolsHubDialog.kt')
            queue = (root/'app/src/main/java/dev/nooir/mangabridge/NooirActivityQueueDialog.kt')
            self.assertTrue(hub.exists())
            self.assertTrue(queue.exists())
            self.assertIn('NooirToolsHubDialog', more_tab_text)
            self.assertIn('onClickNooirTools', more_tab_text)
            self.assertEqual(more_screen_text.count('title = "Nooir Tools"'), 1)
            self.assertIn('onClickNooirTools', more_screen_text)
            for dialog in (
                'NooirActivityQueueDialog',
                'AnyFileTransferDialog',
                'NooirWebToReaderDialog',
                'NooirNovelBatchDialog',
                'NooirPdfToEpubDialog',
                'NooirDeviceFilesDialog',
            ):
                self.assertIn(dialog, hub.read_text(), dialog)
            self.assertIn('getWorkInfosForUniqueWorkFlow', queue.read_text())
            self.assertIn('cancelUniqueWork(NooirDeviceWorkQueue.NAME)', queue.read_text())
            self.assertIn('Cancel entire Nooir queue', queue.read_text())
            # Mihon's native download queue stays present.
            self.assertIn('onClickDownloadQueue', more_screen_text)
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirWebNovel.kt').exists())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirNovelBatchWorker.kt').exists())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirDeviceFileClient.kt').exists())
            self.assertIn('getWorkInfosForUniqueWorkFlow', (root/'app/src/main/java/dev/nooir/mangabridge/AnyFileTransferDialog.kt').read_text())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirPdfToEpub.kt').exists())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirPdfExportWorker.kt').exists())
            self.assertIn('pdfbox-android', (app/'build.gradle.kts').read_text())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirWebExportWorker.kt').exists())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/ImportedMangaConverter.kt').exists())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/AnyFileTransferDialog.kt').exists())
            self.assertNotIn('chapters.size <= 5', (root/'app/src/main/java/dev/nooir/mangabridge/MihonNooirExporter.kt').read_text())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/NooirTransferWorker.kt').exists())
            self.assertTrue((root/'app/src/main/java/dev/nooir/mangabridge/MangaConversionOptions.kt').exists())

            # Shared JVM model and codec helpers must be the exact files Android receives.
            shared_options = root/'app/src/main/java/dev/nooir/mangabridge/MangaConversionSettingsCore.kt'
            self.assertTrue(shared_options.exists())
            self.assertIn('data class MangaConversionOptions(', shared_options.read_text())
            self.assertNotIn('import android.', shared_options.read_text())
            self.assertIn('MangaConversionOptions.Companion.load', (root/'app/src/main/java/dev/nooir/mangabridge/MangaConversionOptions.kt').read_text())
            for helper in ('GrayscalePng.kt', 'NaturalPageOrder.kt'):
                pure = root/'app/src/main/java/dev/nooir/bridge'/helper
                self.assertTrue(pure.exists(), helper)
                self.assertNotIn('import android.', pure.read_text())
            self.assertIn('GrayscalePng.encode(page)', (root/'app/src/main/java/dev/nooir/mangabridge/MihonNooirExporter.kt').read_text())

            opts=(root/'app/src/main/java/dev/nooir/mangabridge/MangaConversionOptions.kt').read_text()
            self.assertIn('overlapPercent', opts)
            self.assertIn('orientation', opts)
            self.assertIn('landscapeClockwise', opts)
            self.assertTrue((root/'app/src/main/java/dev/nooir/bridge/PageSlicePlanner.kt').exists())
            self.assertIn('OpenMultipleDocuments', (root/'app/src/main/java/dev/nooir/mangabridge/AnyFileTransferDialog.kt').read_text())
            self.assertIn('getWorkInfoByIdFlow', (root/'app/src/main/java/dev/nooir/mangabridge/AnyFileTransferDialog.kt').read_text())
            self.assertIn('MangaConversionSettings', (root/'app/src/main/java/dev/nooir/mangabridge/NooirExportDialog.kt').read_text())
            self.assertIn('onProgress', (root/'app/src/main/java/dev/nooir/bridge/NooirUpload.kt').read_text())
            # Regression: a failed book should not poison the WorkManager FIFO chain.
            work_dir = root/'app/src/main/java/dev/nooir/mangabridge'
            queue_source = (work_dir/'NooirDeviceWorkQueue.kt').read_text()
            self.assertIn('nooir_job_failed', queue_source)
            self.assertIn('hasFailed', queue_source)
            worker_names = (
                'NooirMangaExportWorker.kt', 'NooirTransferWorker.kt',
                'NooirWebExportWorker.kt', 'NooirPdfExportWorker.kt',
                'NooirNovelBatchWorker.kt',
            )
            for filename in worker_names:
                content = (work_dir/filename).read_text()
                self.assertIn('NooirDeviceWorkQueue.failed', content, filename)
                self.assertNotIn('Result.failure(', content, filename)
            activity = (work_dir/'NooirActivityQueueDialog.kt').read_text()
            self.assertIn('NooirDeviceWorkQueue.hasFailed(job)', activity)
            self.assertIn('cancelUniqueWork', activity)
            self.assertIn('confirmCancelAll', activity)
            for filename in (
                'AnyFileTransferDialog.kt', 'NooirNovelBatchDialog.kt',
                'NooirWebToReaderDialog.kt', 'NooirPdfToEpubDialog.kt',
            ):
                self.assertNotIn('cancelWorkById', (work_dir/filename).read_text(), filename)

            # Destination names must be checked before conversion, not only at upload.
            guard = (work_dir/'NooirDestinationGuard.kt').read_text()
            self.assertIn('requireOnReader', guard)
            self.assertIn('requireInPhoneFolder', guard)
            upload = (root/'app/src/main/java/dev/nooir/bridge/NooirUpload.kt').read_text()
            self.assertIn('NooirDestinationGuard.requireOnReader', upload)
            self.assertIn('filenameOverride', upload)
            for filename in ('NooirMangaExportWorker.kt', 'NooirTransferWorker.kt',
                             'NooirWebExportWorker.kt', 'NooirPdfExportWorker.kt',
                             'NooirNovelBatchWorker.kt'):
                self.assertIn('NooirDestinationGuard.requireOnReader',
                              (work_dir/filename).read_text(), filename)
            self.assertIn('KEY_OUTPUT_NAMES', (work_dir/'AnyFileTransferDialog.kt').read_text())
            self.assertIn('outputBaseOverride', (work_dir/'ImportedMangaConverter.kt').read_text())

            # Users can choose every discoverable public novel chapter without 80-chapter truncation.
            novel = (work_dir/'NooirWebNovel.kt').read_text()
            self.assertIn('endAt: Int = Int.MAX_VALUE', novel)
            self.assertNotIn('MAX_CHAPTERS', novel)
            novel_dialog = (work_dir/'NooirNovelBatchDialog.kt').read_text()
            self.assertIn('allChapters', novel_dialog)
            self.assertIn('Int.MAX_VALUE', novel_dialog)
            self.assertIn('NooirNovelBatchWorker.NAMES', novel_dialog)
            # Genebook-inspired manual URL combination is opt-in and does not
            # replace auto-discovery or one-EPUB-per-story workflows.
            combined = (work_dir/'NooirWebPageBook.kt')
            self.assertTrue(combined.exists())
            combined_source = combined.read_text()
            self.assertIn('ReflowEpubWriter.write', combined_source)
            self.assertIn('NooirWebArticle.appendChapter', combined_source)
            self.assertIn('chapterTitles.getOrNull(index)', combined_source)
            self.assertIn('Thread.sleep(1300L)', combined_source)
            self.assertIn('combinePages', novel_dialog)
            self.assertIn('NooirNovelBatchWorker.COMBINE_PAGES', novel_dialog)
            self.assertIn('NooirNovelBatchWorker.URL_MANIFEST', novel_dialog)
            # Both Web Link → EPUB and Web Novels must expose the same
            # multi-link mode; no duplicated conversion or WorkManager path.
            web_dialog = (work_dir/'NooirWebToReaderDialog.kt').read_text()
            self.assertIn('Multiple web links → one EPUB', web_dialog)
            self.assertIn('NooirNovelBatchDialog(', web_dialog)
            self.assertIn('initialCombinePages = true', web_dialog)
            self.assertIn('initialUrls = url.trim()', web_dialog)
            self.assertIn('initialCombinePages: Boolean = false', novel_dialog)
            self.assertIn('initialUrls: String = ""', novel_dialog)
            self.assertIn('NooirWebExportWorker.URL to url.trim()', web_dialog)
            self.assertIn('nooir-webpages-', novel_dialog)
            worker = (work_dir/'NooirNovelBatchWorker.kt').read_text()
            self.assertIn('NooirWebPageBook.convert', worker)
            self.assertIn('NooirDestinationGuard.requireInPhoneFolder', worker)
            self.assertIn('NooirDestinationGuard.requireOnReader', worker)
            self.assertIn('manifestFile?.delete()', worker)
            self.assertIn('128 * 1024', worker)
            # Regression from user feedback: missing XTC/XTCH book covers
            # must not be silently omitted while the manga job reports success.
            manga_export = (work_dir/'MihonNooirExporter.kt').read_text()
            self.assertIn('NooirExportPreflightException.COVER', manga_export)
            self.assertIn('NooirExportPreflightException.CHAPTERS', manga_export)
            self.assertIn('NooirExportPreflightException.RETRY', manga_export)
            self.assertIn('tmp.outputStream().use', manga_export)
            self.assertLess(manga_export.index('NooirExportPreflightException.COVER'),
                            manga_export.index('tmp.outputStream().use'))
            self.assertIn('yield(cover)', manga_export)
            self.assertIn('Preparing actual book cover', manga_export)
            self.assertIn('val preparedCover', manga_export)
            self.assertIn('skippedChapters', manga_export)
            self.assertIn('KEY_CONFIRMATION_KIND', (work_dir/'NooirMangaExportWorker.kt').read_text())
            self.assertIn('NooirMangaExportWorker.resume', activity)
            self.assertIn('Selected chapters:', activity)
            self.assertIn('Show details', activity)
            self.assertIn('selectedFormat.resolved(device)', (work_dir/'NooirExportDialog.kt').read_text())
            self.assertIn('if (isXtc)', opts)
            self.assertIn('if (isEpub || supportsColor)', opts)
            cover_source = (work_dir/'NooirMangaCover.kt').read_text()
            self.assertIn('imageLooksValid', cover_source)
            self.assertIn('inJustDecodeBounds = true', cover_source)
            self.assertIn('source.getMangaUpdate(', cover_source)
            self.assertIn('fetchDetails = true', cover_source)
            self.assertIn('fetchChapters = false', cover_source)
            self.assertIn('fetchThumbnail(updatedUrl)', cover_source)
            self.assertIn('getCustomCoverFile(manga.id)', cover_source)
            self.assertLess(cover_source.index('getCustomCoverFile(manga.id)'),
                            cover_source.index('source.getMangaUpdate('))
            self.assertIn('Finding or refreshing series cover', manga_export)
            # Public HTML pages may be WordPress / Elementor or a story's
            # landing page, which must be distinguished from chapter content.
            web = (work_dir/'NooirWebArticle.kt').read_text()
            self.assertIn('elementor-widget-text-editor', web)
            self.assertIn('additional text using JavaScript', web)
            self.assertIn('application/ld+json', web)
            self.assertIn('articleBody', web)
            self.assertIn('w-richtext', web)
            # Wattpad: public story metadata may list chapters that the
            # JS-powered HTML landing page does not expose.
            wattpad = (work_dir/'NooirWattpadPublic.kt').read_text()
            self.assertIn('/api/v3/stories/', wattpad)
            self.assertIn('fromPublicStoryJson', wattpad)
            self.assertIn('optJSONArray("parts")', wattpad)
            self.assertIn('!part.optBoolean("draft")', wattpad)
            # Discovery moved to the shared analyze/convert path. Check that
            # both routes still use the same public Wattpad metadata fallback.
            discovery = (work_dir/'NooirWebChapterDiscovery.kt').read_text()
            self.assertIn('NooirWebChapterDiscovery.chapters(storyUrl, page)', novel)
            self.assertIn('NooirWattpadPublic.discover(storyUrl)', discovery)
            self.assertIn('NooirWebNovel.discover(page)', discovery)
            self.assertIn('NooirWebArticle.appendChapter', novel)
            self.assertIn('NooirWebArticle.previewChapterText', novel_dialog)
            self.assertNotIn('storytext?id=', wattpad)
            self.assertNotIn('Cookie', wattpad)
            novel = (work_dir/'NooirWebNovel.kt').read_text()
            self.assertIn('visibleWattpadPart', novel)
            # The representative 313-page illustrated text PDF has ~28pt line
            # spacing and ~36pt paragraph gaps. A hardcoded 22pt break splits
            # almost every real book line into its own EPUB paragraph.
            pdf_converter = (work_dir/'NooirPdfToEpub.kt').read_text()
            self.assertIn('fontSizeInPt', pdf_converter)
            self.assertIn('PdfReflowLines.paragraphs(', pdf_converter)
            self.assertIn('paragraphs.sumOf { it.text.length }', pdf_converter)
            self.assertIn('first?.xDirAdj', pdf_converter)
            geometry = (root/'app/src/main/java/dev/nooir/bridge/PdfReflowLines.kt').read_text()
            self.assertIn('val paragraphGap =', geometry)
            self.assertIn('val dropCaps =', geometry)
            self.assertIn('line.y >= pageHeight * 0.84f', geometry)
            self.assertNotIn('line.y - lastY > 22f', pdf_converter)
            self.assertIn('finishSection()', pdf_converter)
            self.assertIn('isCover = index == 0', pdf_converter)
            self.assertIn('titleOverride: String?', pdf_converter)
            self.assertIn('authorOverride: String?', pdf_converter)
            pdf_dialog = (work_dir/'NooirPdfToEpubDialog.kt').read_text()
            self.assertIn('NooirPdfExportWorker.BOOK_TITLE', pdf_dialog)
            self.assertIn('NooirPdfExportWorker.BOOK_AUTHOR', pdf_dialog)
            self.assertIn('NooirPdfExportWorker.OUTPUT_FORMAT', pdf_dialog)
            self.assertIn('NooirPdfExportWorker.DEVICE', pdf_dialog)
            self.assertIn('"XTC"', pdf_dialog)
            self.assertIn('"XTCH"', pdf_dialog)
            pdf_xtc = (work_dir/'NooirPdfToXtc.kt').read_text()
            self.assertIn('PdfRenderer', pdf_xtc)
            self.assertIn('XtcCodec.write', pdf_xtc)
            self.assertIn('GrayscaleConverter.dither', pdf_xtc)
            pdf_worker = (work_dir/'NooirPdfExportWorker.kt').read_text()
            self.assertIn('NooirPdfToXtc.convert', pdf_worker)
            self.assertIn('NooirPdfToEpub.convert', pdf_worker)


if __name__=='__main__': unittest.main()