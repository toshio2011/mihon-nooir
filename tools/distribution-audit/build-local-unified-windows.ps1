# Local-only source build of the unified managed Nooir Hub QA candidate.
# Requires Windows x64, Java 21 JDK, Gradle 8.12.1, Git Bash and Python 3.
# No prebuilt Android SDK compatibility JAR is used.
# Never uploads or promotes an executable. Use a new folder, not your library.
[CmdletBinding()]
param(
  [Parameter(Mandatory=$true)][string]$BuildRoot,
  [string]$PriorInventoryZip = (Join-Path $PSScriptRoot 'prior-inventory.zip'),
  [ValidateSet('062040ea1de7c885caf7399057d4baa362c43b18','fbd036a2d27cf5c8688152231fbc3cf75e9802f9','7a5683e09112ea7d5d0aca7d8eb0843022493cc1','6284639cf45395006c2b0250ce922aad8ceb95d3')][string]$ApplicationCommit = '6284639cf45395006c2b0250ce922aad8ceb95d3',
  [string]$GitBash = "$env:ProgramFiles\Git\bin\bash.exe",
  [switch]$VerifyLauncher
)
$ErrorActionPreference = 'Stop'
Set-StrictMode -Version Latest
# The frozen launcher verifier predates strict mode. GraphQL success
# legitimately omits "errors"; strict mode makes its property access throw,
# and its readiness polling catches and discards that exception. Keep strict
# mode for this wrapper, but run the existing verifier in its intended scope.
function Invoke-LocalLauncherVerification {
  param([Parameter(Mandatory=$true)][hashtable]$Arguments)
  Set-StrictMode -Off
  & ./desktop/windows/verify-launcher.ps1 @Arguments
}
# Self-contained regression probe: reproduce the exact successful GraphQL
# response shape and verify that the scoped compatibility rule accepts it.
$successResponse = '{"data":{"sources":{"nodes":[{"id":"0"}]}}}' | ConvertFrom-Json
$strictRejected = $false
try { $null = $successResponse.errors } catch { $strictRejected = $true }
if (!$strictRejected) { throw 'Expected strict mode to reject an absent optional GraphQL errors property' }
$compatReady = & {
  Set-StrictMode -Off
  !$successResponse.errors -and $null -ne $successResponse.data.sources.nodes
}
if (!$compatReady) { throw 'Verifier compatibility regression: successful GraphQL response rejected' }
$stillStrict = $false
try { $null = $successResponse.errors } catch { $stillStrict = $true }
if (!$stillStrict) { throw 'Wrapper strict-mode protection was lost' }
Write-Host 'PASS: GraphQL optional-errors regression reproduced; verifier compatibility scope preserves wrapper strict mode'
if ($PSVersionTable.PSVersion.Major -lt 7 -or $env:OS -ne 'Windows_NT' -or ![Environment]::Is64BitOperatingSystem) { throw 'Windows x64 required' }
$root = [IO.Path]::GetFullPath($BuildRoot)
if (Test-Path -LiteralPath $root) { throw 'Choose a new build directory' }
if (!(Test-Path -LiteralPath $GitBash -PathType Leaf)) { throw 'Git for Windows Bash required; use -GitBash if installed elsewhere' }
foreach ($command in @('git','python','gradle')) {
  if (!(Get-Command $command -ErrorAction SilentlyContinue)) { throw "Missing prerequisite: $command" }
}
if (!$env:JAVA_HOME -or !(Test-Path -LiteralPath "$env:JAVA_HOME/bin/java.exe") -or !(Test-Path -LiteralPath "$env:JAVA_HOME/bin/javac.exe")) { throw 'JAVA_HOME must identify a JDK 21 installation' }
function Run([scriptblock]$Command) {
  & $Command
  if ($LASTEXITCODE -ne 0) { throw "Native command failed ($LASTEXITCODE): $Command" }
}
$javaVersion = (& "$env:JAVA_HOME/bin/java.exe" -version 2>&1 | Out-String)
if ($LASTEXITCODE -ne 0 -or $javaVersion -notmatch 'version "21(?:\.|")') { throw 'JDK 21 required' }
$gradleVersion = (& gradle --version | Out-String)
if ($LASTEXITCODE -ne 0 -or $gradleVersion -notmatch '(?m)^Gradle 8\.12\.1\s*$') { throw 'Gradle 8.12.1 required' }
Run { & $GitBash -c 'command -v curl && command -v base64 && command -v sha256sum && command -v javac && command -v gradle' }
# Fetch the metadata-only artifact if not supplied. GitHub CLI must be
# authenticated; never fetch a prebuilt SDK or executable here.
$downloadedPrior = $null
if (!(Test-Path -LiteralPath $PriorInventoryZip -PathType Leaf)) {
  if (!(Get-Command gh -ErrorAction SilentlyContinue)) { throw 'Provide prior-inventory.zip or install/authenticate GitHub CLI (gh auth login)' }
  $downloadedPrior = Join-Path ([IO.Path]::GetTempPath()) ("nooir-class-inventory-"+[guid]::NewGuid().ToString()+".zip")
  try {
    # Avoid PowerShell text redirection corrupting binary bytes on older 7.x.
    $env:NOOIR_PRIOR_DOWNLOAD = $downloadedPrior
    Run { & $GitBash -c 'gh api repos/toshio2011/mihon-nooir/actions/artifacts/15560562217/zip > "$(cygpath -u "$NOOIR_PRIOR_DOWNLOAD")"' }
    if ((Get-FileHash -LiteralPath $downloadedPrior -Algorithm SHA256).Hash.ToLowerInvariant() -cne '553f3069ab4e69ab32c4302705c24793b3c94a18fb9f3af7b4f22f086641dcac') { throw 'Downloaded metadata inventory checksum mismatch' }
    $PriorInventoryZip = $downloadedPrior
  } catch {
    Remove-Item -LiteralPath $downloadedPrior -Force -ErrorAction SilentlyContinue
    throw
  } finally { Remove-Item Env:NOOIR_PRIOR_DOWNLOAD -ErrorAction SilentlyContinue }
}
$prior = (Resolve-Path -LiteralPath $PriorInventoryZip).Path
if ((Get-FileHash -LiteralPath $prior -Algorithm SHA256).Hash.ToLowerInvariant() -cne '553f3069ab4e69ab32c4302705c24793b3c94a18fb9f3af7b4f22f086641dcac') { throw 'Prior metadata inventory checksum mismatch' }
$pin = $ApplicationCommit
$recipePin = '2777e0f0168cabdad2dc099b5070f492c96a078f'
$upstreamPin = '40bc5da57820324ed0ae724cbbc020cc4673b594'
New-Item -ItemType Directory -Path $root | Out-Null
$source = Join-Path $root 'source'
$oldTemp = $env:RUNNER_TEMP
$env:RUNNER_TEMP = Join-Path $root 'logs'
New-Item -ItemType Directory -Path $env:RUNNER_TEMP | Out-Null
Push-Location $root
try {
  Run { git clone --no-checkout https://github.com/toshio2011/mihon-nooir.git $source }
  Run { git -C $source checkout --detach $pin }
  Set-Location $source
  Run { git worktree add --detach audit-recipe $recipePin }
  Copy-Item -LiteralPath $prior -Destination 'prior-inventory.zip'
  if ($downloadedPrior) { Remove-Item -LiteralPath $downloadedPrior -Force; $downloadedPrior = $null }
  Run { git clone --no-checkout https://github.com/Suwayomi/Suwayomi-Server.git upstream }
  Run { git -C upstream checkout --detach $upstreamPin }
  Run { python tools/backend-unified/apply_unified.py upstream }
  Run { python audit-recipe/tools/distribution-audit/apply_windows_only_payload.py upstream }
  Run { git -C upstream diff --check }
  Run { & $GitBash audit-recipe/tools/distribution-audit/generate_unified_stubs.sh }
  Push-Location upstream
  try {
    if ($pin -in @('7a5683e09112ea7d5d0aca7d8eb0843022493cc1','6284639cf45395006c2b0250ce922aad8ceb95d3')) {
      Run { & ./gradlew.bat --no-daemon --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8' '-Pkotlin.compiler.execution.strategy=in-process' --stacktrace :server:shadowJar :server:test --tests '*PortableNotesRoundTripTest' --tests '*BackupFlagsRoundTripTest' --tests '*CategoryOrderRoundTripTest' --tests '*NooirRemoteProgressTest' }
    } else {
      Run { & ./gradlew.bat --no-daemon --max-workers=2 '-Dorg.gradle.jvmargs=-Xmx4g -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8' '-Pkotlin.compiler.execution.strategy=in-process' --stacktrace :server:shadowJar :server:test --tests '*PortableNotesRoundTripTest' --tests '*BackupFlagsRoundTripTest' --tests '*CategoryOrderRoundTripTest' }
    }
  } finally { Pop-Location }
  $jars = @(Get-ChildItem -LiteralPath 'upstream/server/build' -Filter 'Suwayomi-Server-*.jar' -File)
  if ($jars.Count -ne 1) { throw 'Expected one rebuilt backend JAR' }
  $stage = Join-Path $root 'backend-staging'
  New-Item -ItemType Directory -Path $stage | Out-Null
  $jar = Join-Path $stage 'Suwayomi-Server-v2.4.2366.jar'
  Copy-Item -LiteralPath $jars[0].FullName -Destination $jar
  $hash = (Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash.ToLowerInvariant()
  $entries = & "$env:JAVA_HOME/bin/jar.exe" tf $jar
  if ($LASTEXITCODE -ne 0 -or $entries -notcontains 'dev/nooir/backend/security/VerifiedInstallIdentity.class' -or $entries -notcontains 'com/android/apksig/ApkVerifier.class') { throw 'Missing verified backend implementation' }
  if ($entries -contains 'dorkbox/systemTray/gnomeShell/appindicator.zip') { throw 'Unexpected Linux-only GNOME resource' }
  $old = '2257819dedbbec1b381a11bd9e1463ee150a829b763796e2b90ccf5a9d88abd1'
  $paths = @('desktop/compose-preview/src/main/kotlin/ComposeBackend.kt','tests/ComposeBackendCacheSmoke.kt')
  try {
    foreach ($path in $paths) {
      $full = (Resolve-Path -LiteralPath $path).Path
      $text = [IO.File]::ReadAllText($full)
      if ([regex]::Matches($text,[regex]::Escape($old)).Count -ne 1) { throw "Unexpected QA digest anchor: $path" }
      [IO.File]::WriteAllText($full,$text.Replace($old,$hash))
    }
    Run { gradle -p desktop/compose-preview qaBackendCacheImport "-PqaBackendJar=$jar" --no-daemon --stacktrace }
    Run { gradle -p desktop/compose-preview createDistributable --no-daemon --stacktrace }
    $image = 'desktop/compose-preview/build/compose/binaries/main/app/MihonNooir-Compose-Preview'
    $portable = Join-Path $root 'Nooir-Hub-local-QA'
    Copy-Item -LiteralPath $image -Destination $portable -Recurse
    Copy-Item -LiteralPath $env:JAVA_HOME -Destination "$portable/backend-java" -Recurse
    New-Item -ItemType Directory -Path "$portable/backend-repair" | Out-Null
    Copy-Item -LiteralPath $jar -Destination "$portable/backend-repair/Suwayomi-Server-v2.4.2366.jar"
    if ((Get-FileHash -LiteralPath "$portable/backend-repair/Suwayomi-Server-v2.4.2366.jar" -Algorithm SHA256).Hash.ToLowerInvariant() -ne $hash) { throw 'Bundled JAR changed' }
    if (!(Test-Path -LiteralPath "$portable/MihonNooir-Compose-Preview.exe") -or !(Test-Path -LiteralPath "$portable/backend-java/bin/java.exe")) { throw 'Portable runtime incomplete' }
    # Test the actual copied full JDK, not the build host's Java on PATH.
    Run { & "$portable/backend-java/bin/java.exe" -version }
    foreach ($name in @('bin/java.exe','bin/server/jvm.dll','release','lib/modules')) {
      if ((Get-FileHash -LiteralPath (Join-Path "$portable/backend-java" $name) -Algorithm SHA256).Hash -cne
          (Get-FileHash -LiteralPath (Join-Path $env:JAVA_HOME $name) -Algorithm SHA256).Hash) { throw "Copied backend Java differs: $name" }
    }
    $evidence = Join-Path $root 'inventory'
    Run { python tools/distribution-audit/inventory_package.py $portable $evidence --application-commit $pin --backend-commit $upstreamPin }
    $patch = @(git diff --no-ext-diff -- $paths)
    if ($LASTEXITCODE -ne 0 -or !$patch.Count) { throw 'Missing scratch application patch' }
    [IO.File]::WriteAllLines((Join-Path $evidence 'application-qa.patch'),[string[]]$patch)
    [IO.File]::WriteAllText((Join-Path $evidence 'backend-sha256.txt'),$hash)
    # User-owned isolated QA directory is separate from the image and existing library.
    $qa = Join-Path $root 'isolated-test-library'
    New-Item -ItemType Directory -Path $qa | Out-Null
    [IO.File]::WriteAllText((Join-Path $qa '.nooir-isolated-backend-qa'),'NOOIR_ISOLATED_BACKEND_QA_V1')
    $launcher = @'
$ErrorActionPreference = 'Stop'
$qa = Join-Path $PSScriptRoot 'isolated-test-library'
$marker = Join-Path $qa '.nooir-isolated-backend-qa'
if (!(Test-Path -LiteralPath $marker) -or [IO.File]::ReadAllText($marker).Trim() -cne 'NOOIR_ISOLATED_BACKEND_QA_V1') { throw 'Isolated QA marker missing' }
if (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue) { throw 'Another reading service is listening; close it before this isolated test' }
$env:MIHONNOOIR_DATA_DIR = $qa
$env:MIHONNOOIR_PATCHED_BACKEND_QA = '1'
$exe = Join-Path $PSScriptRoot 'Nooir-Hub-local-QA/MihonNooir-Compose-Preview.exe'
Start-Process -FilePath $exe -WorkingDirectory (Split-Path $exe)
'@
    [IO.File]::WriteAllText((Join-Path $root 'Start-Nooir-Hub-QA.ps1'),$launcher)
    if ($VerifyLauncher) {
      # Exercise the exact locally assembled portable image, without touching
      # the owner's real library. Use a separate disposable smoke-test root.
      # verify-launcher.ps1 requires a dedicated descendant of RUNNER_TEMP.
      $smoke = Join-Path $env:RUNNER_TEMP ('qa-' + [guid]::NewGuid().ToString('N').Substring(0,12))
      New-Item -ItemType Directory -Path $smoke | Out-Null
      [IO.File]::WriteAllText((Join-Path $smoke '.nooir-isolated-backend-qa'),'NOOIR_ISOLATED_BACKEND_QA_V1')
      if (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue) { throw 'Another reading service is listening; close it before launcher verification' }
      $savedQa = $env:MIHONNOOIR_PATCHED_BACKEND_QA
      try {
        $env:MIHONNOOIR_PATCHED_BACKEND_QA = '1'
        $title = "Nooir Hub · $((Get-Content config/version.txt -Raw).Trim())-preview · Compose experiment"
        $exe = Join-Path $portable 'MihonNooir-Compose-Preview.exe'
        Invoke-LocalLauncherVerification @{ExePath=$exe;ExpectedTitle=$title;ExistingQaDataDir=$smoke;CancelManagedSetup=$true}
        if (Test-Path -LiteralPath (Join-Path $smoke 'server-cache/nooir-owned-upload-qa/Suwayomi-Server-v2.4.2366.jar')) { throw 'Cancelled setup populated managed cache' }
        # Same local fixture as the successful consolidated staging run.
        # Never read or write the user's real library.
        Add-Type -AssemblyName System.Drawing
        foreach ($chapter in 1..2) {
          $folder = Join-Path $smoke ('managed-suwayomi/local/Nooir Packaged Persistence Contract/Chapter {0:D2}' -f $chapter)
          New-Item -ItemType Directory -Path $folder -Force | Out-Null
          foreach ($page in 1..2) {
            $bitmap = [System.Drawing.Bitmap]::new(64,96)
            $graphics = [System.Drawing.Graphics]::FromImage($bitmap)
            try {
              $graphics.Clear($(if ($page -eq 1) { [System.Drawing.Color]::Red } else { [System.Drawing.Color]::Blue }))
              $bitmap.Save((Join-Path $folder ('page{0:D2}.png' -f $page)),[System.Drawing.Imaging.ImageFormat]::Png)
            } finally { $graphics.Dispose(); $bitmap.Dispose() }
          }
        }
        Invoke-LocalLauncherVerification @{ExePath=$exe;ExpectedTitle=$title;ExistingQaDataDir=$smoke;RequireManagedBackend=$true;InstallManagedBackend=$true;SeedManagedPersistence=$true}
        $cache = Join-Path $smoke 'server-cache/nooir-owned-upload-qa/Suwayomi-Server-v2.4.2366.jar'
        if ((Get-FileHash -LiteralPath $cache -Algorithm SHA256).Hash.ToLowerInvariant() -cne $hash) { throw 'Local launcher cache differs' }
        Invoke-LocalLauncherVerification @{ExePath=$exe;ExpectedTitle=$title;ExistingQaDataDir=$smoke;RequireManagedBackend=$true;VerifyManagedPersistence=$true}
        $serverLog = Join-Path $smoke 'managed-suwayomi/server-output.log'
        if (!(Test-Path -LiteralPath $serverLog)) { throw 'Owned backend log missing' }
        if (@(Select-String -LiteralPath $serverLog -SimpleMatch 'PASS: owned backend exited normally through private stdin pipe').Count -ne 2) { throw 'Expected two normal owned backend exits' }
        Write-Host 'PASS: local wrapper portable launcher cancellation, managed setup and restart'
        [IO.File]::WriteAllText((Join-Path $evidence 'local-launcher-proof.txt'),"PASS: local wrapper portable launcher cancellation, managed setup and restart; persistence and two normal owned exits; backend SHA256 $hash")
      } catch {
        # Capture only synthetic isolated test diagnostics. No backend JAR,
        # reading library, cookie DB, or account data is uploaded.
        $cache = Join-Path $smoke 'server-cache/nooir-owned-upload-qa/Suwayomi-Server-v2.4.2366.jar'
        $status = [ordered]@{error=$_.Exception.Message;cachePresent=(Test-Path -LiteralPath $cache);cacheSha256=$null;expectedSha256=$hash;serverLogPresent=(Test-Path -LiteralPath (Join-Path $smoke 'managed-suwayomi/server-output.log'))}
        if ($status.cachePresent) { $status.cacheSha256=(Get-FileHash -LiteralPath $cache -Algorithm SHA256).Hash.ToLowerInvariant() }
        $status | ConvertTo-Json | Set-Content -LiteralPath (Join-Path $evidence 'local-launcher-failure.json')
        $status | ConvertTo-Json -Compress | Write-Host
        throw
      } finally {
        foreach ($item in @('setup-focus.log','managed-suwayomi/server-output.log','persistence-seed-proof.txt','persistence-restart-proof.txt')) {
          $file = Join-Path $smoke $item
          if (Test-Path -LiteralPath $file -PathType Leaf) {
            $name = Split-Path $item -Leaf
            Get-Content -LiteralPath $file -Tail 120 | Set-Content -LiteralPath (Join-Path $evidence ("local-smoke-"+$name))
            if ($name -eq 'server-output.log') { Get-Content -LiteralPath $file -Tail 80 | Write-Host }
          }
        }
        $env:MIHONNOOIR_PATCHED_BACKEND_QA = $savedQa
      }
    }
    $zip = Join-Path $root 'Nooir-Hub-Windows-local-QA.zip'
    Push-Location $root
    try {
      Run { python -m zipfile -c $zip 'Nooir-Hub-local-QA' 'Start-Nooir-Hub-QA.ps1' 'isolated-test-library/.nooir-isolated-backend-qa' }
      Run { python -m zipfile -t $zip }
    } finally { Pop-Location }
    Write-Host "Local-only image built; launch with PowerShell: $root\Start-Nooir-Hub-QA.ps1"
    Write-Host "Local portable ZIP: $zip"
    Write-Host "ZIP SHA-256: $((Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLowerInvariant())"
    Write-Host "Backend SHA-256: $hash"
    Write-Host 'Personal isolated QA build only, not a public release. Physical device acceptance and distribution review remain open. Do not redistribute.'
  } finally {
    Run { git restore -- $paths }
  }
} finally {
  Pop-Location
  $env:RUNNER_TEMP = $oldTemp
  if ($downloadedPrior) { Remove-Item -LiteralPath $downloadedPrior -Force -ErrorAction SilentlyContinue }
}
