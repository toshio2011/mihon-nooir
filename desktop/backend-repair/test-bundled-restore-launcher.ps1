param([string]$PackageRoot)
$ErrorActionPreference='Stop'
$root=(Resolve-Path -LiteralPath $PackageRoot).Path
$exe=Join-Path $root 'Nooir-Hub.exe'
$qa=Join-Path $root 'isolated-test-data'
$bundled=(Resolve-Path (Join-Path $root 'backend-runtime/bin/java.exe')).Path
# Remove external Java from the current environment. The proof must name
# the exact bundled executable, not an installed runner JDK or PATH shim.
$env:PATH=($env:PATH.Split(';') | Where-Object {
  $_ -and !(Test-Path -LiteralPath (Join-Path $_.Trim('"') 'java.exe'))
}) -join ';'
Remove-Item Env:JAVA_HOME -ErrorAction SilentlyContinue
Remove-Item Env:JDK_HOME -ErrorAction SilentlyContinue
Remove-Item Env:NOOIR_QA_BACKEND_JAVA -ErrorAction SilentlyContinue
$p=Start-Process -FilePath $exe -ArgumentList '--verify-java-and-isolation' -PassThru
if (!$p.WaitForExit(60000)) { $p.Kill(); throw 'Java detection did not complete' }
if ($p.ExitCode -ne 0 -or !(Test-Path (Join-Path $qa 'launcher-detection.txt'))) { throw 'Automatic Java detection failed' }
$proof=@(Get-Content (Join-Path $qa 'launcher-detection.txt'))
if ($proof.Count -lt 2 -or $proof[1] -ne $bundled) { throw 'Launcher did not select the package-bundled Java runtime' }
$proof | Write-Host
$env:MIHONNOOIR_PATCHED_BACKEND_QA='1'
# The existing verifier uses a runner-temp data root and checks actual
# setup focus, backend digest, fixture persistence and normal shutdown.
Add-Type -AssemblyName System.Drawing
foreach ($chapter in 1..2) {
  $folder=Join-Path $qa ('managed-suwayomi/local/Nooir Packaged Persistence Contract/Chapter {0:D2}' -f $chapter)
  New-Item -ItemType Directory -Path $folder -Force | Out-Null
  foreach ($page in 1..2) {
    $bitmap=[System.Drawing.Bitmap]::new(64,96)
    $graphics=[System.Drawing.Graphics]::FromImage($bitmap)
    try {
      $graphics.Clear([System.Drawing.Color]::White)
      $graphics.FillRectangle([System.Drawing.Brushes]::Black,5,5,30,30)
      $bitmap.Save((Join-Path $folder ("page-{0:D2}.png" -f $page)),[System.Drawing.Imaging.ImageFormat]::Png)
    } finally {$graphics.Dispose();$bitmap.Dispose()}
  }
}
$title='Nooir Hub · 1.0.22-preview · Compose experiment'
& ./desktop/backend-repair/verify-doubleclick-native.ps1 -ExePath $exe -ExpectedTitle $title -ExistingQaDataDir $qa -CancelManagedSetup
& ./desktop/backend-repair/verify-doubleclick-native.ps1 -ExePath $exe -ExpectedTitle $title -ExistingQaDataDir $qa -RequireManagedBackend -InstallManagedBackend -SeedManagedPersistence
& ./desktop/backend-repair/verify-doubleclick-native.ps1 -ExePath $exe -ExpectedTitle $title -ExistingQaDataDir $qa -RequireManagedBackend -VerifyManagedPersistence
Write-Host 'PASS: double-click launcher automatically selected bundled Java and preserved actual managed backend state across restart'
