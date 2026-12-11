package dev.nooir.desktop.compose

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import dev.nooir.desktop.suwayomi.DesktopBackupExtensions
import dev.nooir.desktop.suwayomi.DesktopBackupTransport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class ExtensionSnapshot(
    val stores: List<DesktopBackupExtensions.Store>,
    val packages: List<DesktopBackupExtensions.Extension>,
)
private data class ExtensionApproval(
    val item: DesktopBackupExtensions.Extension,
    val store: DesktopBackupExtensions.Store,
)

@Composable
internal fun ComposeExtensions(back: () -> Unit) {
    val api = remember { DesktopBackupTransport("http://127.0.0.1:4567") }
    val operations = LocalOperations.current
    val managedQa = LocalManagedBackendQa.current
    val scope = rememberCoroutineScope()
    var snapshot by remember { mutableStateOf<ExtensionSnapshot?>(null) }
    var loading by remember { mutableStateOf(true) }
    var installing by remember { mutableStateOf(false) }
    var revision by remember { mutableStateOf(0) }
    var search by remember { mutableStateOf("") }
    var tab by remember { mutableStateOf("Installed") }
    var approval by remember { mutableStateOf<ExtensionApproval?>(null) }
    var removal by remember { mutableStateOf<DesktopBackupExtensions.Extension?>(null) }
    var updateReview by remember { mutableStateOf<DesktopBackupExtensions.Extension?>(null) }
    var verifiedUpdate by remember { mutableStateOf<DesktopBackupTransport.VerifiedUpdateReview?>(null) }
    var verifyingUpdate by remember { mutableStateOf(false) }
    var updateExecutionConfirmation by remember { mutableStateOf(false) }
    var updateReviewMessage by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var repositoryUrl by remember { mutableStateOf("") }
    var addConfirmation by remember { mutableStateOf(false) }
    var refreshConfirmation by remember { mutableStateOf(false) }
    var addedStore by remember { mutableStateOf<DesktopBackupExtensions.Store?>(null) }
    LaunchedEffect(revision) {
        loading = true
        snapshot = null
        try {
            snapshot = withContext(Dispatchers.IO) {
                ExtensionSnapshot(api.extensionStores(), api.extensionCatalog())
            }
            if (System.getenv("NOOIR_COMPOSE_QA_CAPTURE") == "1") {
                println("QA_EXTENSION_CATALOG_READY")
            }
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { status = "Could not read the local catalogue. Check the server and retry." }
        finally { loading = false }
    }
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = back, enabled = !installing) { Text("‹ Browse") }
            Text("Extensions", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            if (tab != "Repositories") {
                TextButton(onClick = { refreshConfirmation = true },
                    enabled = !loading && !installing && snapshot?.stores?.isNotEmpty() == true) { Text("Refresh catalogue") }
            }
            TextButton(onClick = { revision++ }, enabled = !loading && !installing) { Text("Reload") }
        }
        OutlinedTextField(search, { search = it.take(200) }, label = { Text("Search extensions or repositories") },
            modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !installing)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Installed", "Available", "Updates", "Repositories").forEach { name ->
                val count=snapshot?.packages?.count{it.installed&&it.hasUpdate==true&&!it.obsolete}
                FilterChip(selected = tab == name, onClick = { tab = name }, label = { Text(if(name=="Updates"&&count!=null)"Updates ($count)" else name) }, enabled = !installing)
            }
        }
        if (loading || installing) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (status.isNotBlank()) Text(status, style = MaterialTheme.typography.bodySmall)
        val data = snapshot
        if (data != null) {
            if (tab == "Repositories") {
                val rows = data.stores.filter { it.name.contains(search, true) || it.indexUrl.contains(search, true) }
                Text("${rows.size} configured repositories")
                LazyColumn(Modifier.weight(1f)) {
                    items(rows, key = { it.indexUrl }) { store ->
                        ListItem(headlineContent = { Text(store.name) }, supportingContent = {
                            Column {
                                Text(store.indexUrl)
                                Text(if (store.legacy) "Legacy repository" else "Modern repository")
                                Text("Signing identity: ${store.signingKey.ifBlank { "Unavailable" }}")
                            }
                        })
                        HorizontalDivider()
                    }
                }
                HorizontalDivider()
                OutlinedTextField(repositoryUrl, { repositoryUrl = it.take(2048) },
                    label = { Text("Trusted repository index URL") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), enabled = !installing)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { addConfirmation = true },
                        enabled = repositoryUrl.isNotBlank() && !installing && !loading) { Text("Add repository") }
                    OutlinedButton(onClick = { refreshConfirmation = true },
                        enabled = !installing && !loading && data.stores.isNotEmpty()) { Text("Refresh catalogue") }
                }
                Text("Review repository identity before installing any package. A refresh contacts configured repositories.", style = MaterialTheme.typography.bodySmall)
            } else {
                val rows = remember(data, search, tab) {
                    data.packages.filter { it.installed == (tab != "Available") &&
                        (tab!="Updates"||it.hasUpdate==true&&!it.obsolete) &&
                        (it.name.contains(search, true) || it.pkgName.contains(search, true)) }
                        .sortedBy { it.name.lowercase() }
                }
                Text("${rows.size} extensions")
                if(tab=="Updates")Text(if(managedQa) "Isolated QA: verify and explicitly approve an update against the managed test backend." else "Review an update to verify the actual APK, version and signer. Installation remains disabled in this preview.",style=MaterialTheme.typography.bodySmall)
                if (tab == "Available") Text("Reload reads cached entries. Refresh catalogue checks configured repositories for current versions before approval.",
                    style = MaterialTheme.typography.bodySmall)
                LazyColumn(Modifier.weight(1f)) {
                    items(rows, key = { it.pkgName }) { item ->
                        val store = data.stores.singleOrNull { it.indexUrl == item.indexUrl }
                        val valid = store != null && !item.obsolete && item.versionCode != null &&
                            !item.versionName.isNullOrBlank() && store.signingKey.isNotBlank() &&
                            run {
                                dev.nooir.desktop.suwayomi.DesktopBackupInspector.Store(store.name, store.indexUrl,
                                    store.signingKey, store.legacy, store.extensionListUrl.orEmpty()).reviewableHttps
                            }
                        ListItem(headlineContent = { Text(item.name) }, supportingContent = {
                            Column {
                                Text(item.pkgName)
                                Text("${item.versionName ?: "Unknown version"} · ${store?.name ?: "Unverified repository"}")
                                if (item.obsolete) Text("Obsolete")
                                else if(item.installed&&item.hasUpdate==true)Text("Update available · verification required")
                                else if(item.installed&&item.hasUpdate==null)Text("Update status unavailable")
                            }
                        }, trailingContent = {
                            if (item.installed) Row(verticalAlignment=Alignment.CenterVertically) {
                                if(item.hasUpdate==true&&!item.obsolete)TextButton(onClick={verifiedUpdate=null;updateReviewMessage="";updateReview=item},enabled=!installing&&!verifyingUpdate){Text("Review update")}
                                else Text("Installed")
                                TextButton(onClick={removal=item},enabled=!installing && item.sources.isNotEmpty() &&
                                    0L !in item.sources && item.versionCode!=null && !item.versionName.isNullOrBlank()) { Text("Uninstall") }
                            }
                            else TextButton(onClick = { if (store != null) approval = ExtensionApproval(item, store) },
                                enabled = valid && !installing) { Text(if (valid) "Install" else "Needs review") }
                        })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
    updateReview?.let { item ->
        val store = snapshot?.stores?.singleOrNull { it.indexUrl == item.indexUrl }
        val verified = verifiedUpdate
        if(!updateExecutionConfirmation) AlertDialog(onDismissRequest = { if (!verifyingUpdate) { updateReview=null;verifiedUpdate=null } },
            title = { Text("Extension update review") },
            text = { Column(verticalArrangement=Arrangement.spacedBy(8.dp)) {
                Text(item.name, style=MaterialTheme.typography.titleMedium)
                Text(item.pkgName)
                Text("Installed version: "+(item.versionName ?: "Unknown"))
                Text("Catalogue repository: "+(item.indexUrl ?: "Unknown"))
                if(verifyingUpdate) LinearProgressIndicator(Modifier.fillMaxWidth())
                if(updateReviewMessage.isNotBlank()) Text(updateReviewMessage)
                if(verified!=null) {
                    Text("Verified target: ${verified.targetVersionName} (${verified.targetVersionCode})")
                    Text("Matching installed signer SHA-256:",style=MaterialTheme.typography.bodySmall)
                    Text(verified.targetSignerSha256,style=MaterialTheme.typography.bodySmall)
                    Text("Target APK SHA-256:",style=MaterialTheme.typography.bodySmall)
                    Text(verified.targetApkSha256,style=MaterialTheme.typography.bodySmall)
                    Text("Verification is read-only. No update has been installed.")
                } else Text("Verification contacts the configured repository and checks the APK against the installed signer. Unsupported backends or legacy installations cannot supply verified evidence.")
                Text(if(managedQa) "Isolated managed-backend QA only. Finish active downloads and library updates before execution." else "Update execution is not enabled in this preview.")
            }},
            confirmButton={if(verified!=null && managedQa) Button(onClick={updateExecutionConfirmation=true},enabled=store!=null&&!verifyingUpdate){Text("Review installation")} else Button(onClick={
                val reviewedStore=store ?: return@Button
                verifyingUpdate=true; installing=true; verifiedUpdate=null;updateReviewMessage=""
                scope.launchProtected(operations) {
                    try {
                        verifiedUpdate=withContext(Dispatchers.IO){api.reviewCatalogUpdate(item,reviewedStore)}
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){updateReviewMessage="Verified update review unavailable. The backend may not support verification, the installed signer may be unknown, or the target may have changed. No installation requested."}
                    finally { verifyingUpdate=false;installing=false }
                }
            },enabled=store!=null&&!verifyingUpdate&&verified==null){Text("Verify APK")}},
            dismissButton={TextButton(onClick={updateReview=null;verifiedUpdate=null},enabled=!verifyingUpdate){Text("Close")}})
        if(updateExecutionConfirmation) AlertDialog(
            onDismissRequest={if(!verifyingUpdate)updateExecutionConfirmation=false},
            title={Text("Install verified update in test library?")},
            text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
                Text(item.name)
                Text("Current version: "+item.versionName+" → "+verified?.targetVersionName)
                Text("Repository: "+(item.indexUrl?:"Unknown"))
                Text("Approved APK SHA-256: "+verified?.targetApkSha256,style=MaterialTheme.typography.bodySmall)
                Text("The backend will reverify the exact approved bytes. Only the isolated QA service is eligible. A failed or ambiguous result will never automatically retry or reinstall.")
                if(verifyingUpdate) LinearProgressIndicator(Modifier.fillMaxWidth())
            }},
            confirmButton={Button(enabled=managedQa&&store!=null&&verified!=null&&!verifyingUpdate&&!operations.active,onClick={
                val reviewedStore=store?:return@Button
                val approved=verified?:return@Button
                if(!managedQa)return@Button
                verifyingUpdate=true;installing=true
                scope.launchProtected(operations) {
                    try {
                        val updated=withContext(Dispatchers.IO){api.executeVerifiedCatalogUpdate(item,reviewedStore,approved)}
                        status="Verified update confirmed · "+updated.versionName+"."
                        tab="Installed"
                    }catch(e:CancellationException){throw e}
                    catch(e:DesktopBackupTransport.VerifiedUpdateFailure){
                        status=when(e.readback){
                            DesktopBackupTransport.VerifiedUpdateReadback.NOT_CHECKED -> "Update stopped before execution. Reload and review again."
                            DesktopBackupTransport.VerifiedUpdateReadback.OLD_VERSION -> "Update not confirmed; original installed version still reported. Inspect before retrying."
                            DesktopBackupTransport.VerifiedUpdateReadback.TARGET_VERSION -> "Target version reported, but update outcome requires inspection. Do not retry automatically."
                            else -> "Update outcome uncertain. Inspect installed extensions and backend logs before any further action."
                        }
                    }
                    catch(e:Exception){status="Update outcome unavailable. Inspect installed extensions before retrying."}
                    finally {
                        updateExecutionConfirmation=false;updateReview=null;verifiedUpdate=null
                        verifyingUpdate=false;installing=false;revision++
                    }
                }
            }){Text("Install verified update")}},
            dismissButton={TextButton(enabled=!verifyingUpdate,onClick={updateExecutionConfirmation=false}){Text("Back to review")}})
    }
    if (addConfirmation) AlertDialog(onDismissRequest = { addConfirmation = false },
        title = { Text("Add trusted repository?") },
        text = { Text("Contact this repository and add its metadata to the local reading service?\n\n${repositoryUrl.trim()}\n\nThe server may follow redirects or normalize a legacy index, including updating an existing canonical repository. Only proceed with a URL you trust. No extension is installed by this action.") },
        confirmButton = { Button(onClick = {
            val url = repositoryUrl.trim()
            addConfirmation = false
            installing = true
            addedStore = null
            status = "Contacting repository…"
            scope.launchProtected(operations) {
                try {
                    addedStore = withContext(Dispatchers.IO) { api.addReviewedRepository(url) }
                    repositoryUrl = ""
                    status = "Repository confirmed. Review its identity, then refresh the catalogue."
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { status = "Repository addition not confirmed. Check the catalogue, URL and server TLS trust before retrying. No automatic retry." }
                finally { installing = false; revision++ }
            }
        }) { Text("Approve repository") } },
        dismissButton = { TextButton(onClick = { addConfirmation = false }) { Text("Cancel") } })
    val added = addedStore
    if (added != null) AlertDialog(onDismissRequest = { addedStore = null },
        title = { Text("Review repository identity") },
        text = { Column {
            Text(added.name)
            Text(added.indexUrl)
            Text("Signing identity: ${added.signingKey}")
            Text("Matching metadata does not prove trust. Compare this identity with the repository's official information.")
        } },
        confirmButton = { TextButton(onClick = { addedStore = null }) { Text("Close") } })
    if (refreshConfirmation) AlertDialog(onDismissRequest = { refreshConfirmation = false },
        title = { Text("Refresh extension catalogue?") },
        text = { Text("The local reading service will contact all configured repositories. Metadata and available versions may change. No extension is automatically installed.") },
        confirmButton = { Button(onClick = {
            refreshConfirmation = false
            installing = true
            status = "Refreshing catalogue…"
            scope.launchProtected(operations) {
                try {
                    withContext(Dispatchers.IO) { api.refreshExtensionCatalogue() }
                    status = "Catalogue refresh completed. Review current identities and available packages."
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) { status = "Refresh not confirmed. Reload to inspect the current catalogue." }
                finally { installing = false; revision++ }
            }
        }) { Text("Refresh") } },
        dismissButton = { TextButton(onClick = { refreshConfirmation = false }) { Text("Cancel") } })
    val remove=removal
    if(remove!=null) AlertDialog(onDismissRequest={removal=null},
        title={Text("Uninstall extension?")},
        text={Column(verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(remove.name,style=MaterialTheme.typography.titleMedium)
            Text(remove.pkgName)
            Text("Version: "+remove.versionName)
            Text("Its sources will become unavailable until a compatible extension is reinstalled. Nooir does not request deletion of your library, downloads or notes. Finish active downloads and library updates before continuing.")
        }},
        confirmButton={Button(onClick={
            removal=null;installing=true;status="Uninstalling…"
            scope.launchProtected(operations){
                try {
                    withContext(Dispatchers.IO){api.uninstallCatalogExtension(remove)}
                    status="Uninstall confirmed. Source access requires a compatible extension."
                }catch(e:CancellationException){throw e}
                catch(e:Exception){status="Uninstall not confirmed. Check installed extensions, active downloads and library updates; reload before retrying."}
                finally{installing=false;revision++}
            }
        }){Text("Uninstall")}},
        dismissButton={TextButton(onClick={removal=null}){Text("Cancel")}})
    val pending = approval
    if (pending != null) AlertDialog(
        onDismissRequest = { approval = null },
        title = { Text("Install trusted extension?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(pending.item.name, style = MaterialTheme.typography.titleMedium)
                Text(pending.item.pkgName)
                Text("Version: ${pending.item.versionName} (${pending.item.versionCode})")
                Text("Repository: ${pending.store.indexUrl}")
                Text("Signing identity: ${pending.store.signingKey}")
                Text("Extensions execute code in the local backend. Only install packages from repositories you trust.")
            }
        },
        confirmButton = { Button(onClick = {
            approval = null
            installing = true
            status = "Installing…"
            scope.launchProtected(operations) {
                try {
                    val sources = withContext(Dispatchers.IO) { api.installCatalogExtension(pending.item, pending.store) }
                    status = "Installation confirmed · ${sources.size} exposed sources."
                    tab = "Installed"
                } catch (e: CancellationException) { throw e }
                catch (e: DesktopBackupTransport.CatalogInstallFailure) {
                    status = (e.message ?: e.stage.userMessage) +
                        if (e.stage == DesktopBackupTransport.CatalogInstallStage.REVIEW)
                            " Use Refresh catalogue, then review the current version before installing." else ""
                    if (e.readback == DesktopBackupTransport.CatalogInstallReadback.INSTALLED) tab = "Installed"
                }
                catch (e: Exception) { status = "Installation state uncertain. Check Installed and backend logs before retrying." }
                finally { installing = false; revision++ }
            }
        }) { Text("Approve installation") } },
        dismissButton = { TextButton(onClick = { approval = null }) { Text("Cancel") } })
}
