param([Parameter(Mandatory=$true)][string]$ExePath, [string]$ExistingQaDataDir,
  [string]$ExpectedTitle = 'MihonNooir — Desktop preview', [string]$FixtureLog, [switch]$RequireManagedBackend, [switch]$InstallManagedBackend, [switch]$CancelManagedSetup, [switch]$SeedManagedPersistence, [switch]$VerifyManagedPersistence)
$ErrorActionPreference = 'Stop'
function Get-NooirOwnedProcessIds([int]$RootPid) {
  # Snapshot the entire process tree at once. Match parent identity and
  # creation time to exclude stale PIDs or unrelated processes.
  $snapshot=@(Get-CimInstance Win32_Process)
  $root=@($snapshot | Where-Object { [int]$_.ProcessId -eq $RootPid })
  if ($root.Count -ne 1) { throw 'Owned launcher not present' }
  $owned=@{}
  $owned[$RootPid]=$root[0]
  do {
    $added=$false
    foreach ($row in $snapshot) {
      $pidKey=[int]$row.ProcessId
      $parentKey=[int]$row.ParentProcessId
      if (!$owned.ContainsKey($pidKey) -and $owned.ContainsKey($parentKey) -and
          $row.CreationDate -ge $owned[$parentKey].CreationDate) {
        $owned[$pidKey]=$row
        $added=$true
      }
    }
  } while ($added)
  return @($owned.Keys | ForEach-Object { [int]$_ })
}
# Enumerate native top-level Swing windows by owning PID. The .NET
# MainWindowHandle heuristic can pick an unrelated hidden JVM window.
if (-not ('NooirWindowProbe' -as [type])) { Add-Type -TypeDefinition @'
using System;
using System.Text;
using System.Collections.Generic;
using System.Runtime.InteropServices;
public static class NooirWindowProbe {
  private delegate bool EnumProc(IntPtr hwnd, IntPtr data);
  [DllImport("user32.dll")] private static extern bool EnumWindows(EnumProc callback, IntPtr data);
  [DllImport("user32.dll")] private static extern bool IsWindowVisible(IntPtr hwnd);
  [DllImport("user32.dll", CharSet=CharSet.Unicode)] private static extern int GetWindowText(IntPtr hwnd, StringBuilder text, int length);
  [DllImport("user32.dll")] private static extern uint GetWindowThreadProcessId(IntPtr hwnd, out uint pid);
  [DllImport("user32.dll")] private static extern bool PostMessage(IntPtr hwnd, uint msg, IntPtr w, IntPtr l);
  public static IntPtr Find(int[] owned, string title) {
    IntPtr result = IntPtr.Zero;
    var ids = new HashSet<int>(owned);
    EnumWindows((hwnd, data) => {
      uint pid; GetWindowThreadProcessId(hwnd, out pid);
      if (!ids.Contains((int)pid)) return true;
      var text = new StringBuilder(1024);
      GetWindowText(hwnd, text, text.Capacity);
      bool visible = IsWindowVisible(hwnd);
      Console.WriteLine("Owned window pid=" + pid + " visible=" + visible + " title=" + text);
      if (visible && text.ToString() == title) { result = hwnd; return false; }
      return true;
    }, IntPtr.Zero);
    return result;
  }
  public static bool Close(IntPtr hwnd) { return PostMessage(hwnd, 0x0010, IntPtr.Zero, IntPtr.Zero); }
  [DllImport("user32.dll")] private static extern IntPtr GetForegroundWindow();
  [DllImport("user32.dll")] private static extern bool SetForegroundWindow(IntPtr hwnd);
  public static bool FocusOwned(IntPtr main, int[] ids) {
    uint pid; GetWindowThreadProcessId(GetForegroundWindow(), out pid);
    if (Array.IndexOf(ids,(int)pid)>=0) return true;
    SetForegroundWindow(main);
    GetWindowThreadProcessId(GetForegroundWindow(), out pid);
    return Array.IndexOf(ids,(int)pid)>=0;
  }
}
'@ 
}
$exe = (Resolve-Path -LiteralPath $ExePath).Path
$ownsData = [string]::IsNullOrWhiteSpace($ExistingQaDataDir)
$qaHome = if ($ownsData) {
  Join-Path $env:RUNNER_TEMP ('nooir-launcher-' + [guid]::NewGuid().ToString())
} else {
  $candidate = (Resolve-Path -LiteralPath $ExistingQaDataDir).Path
  $runner = (Resolve-Path -LiteralPath $env:RUNNER_TEMP).Path.TrimEnd('\') + '\'
  if (!$candidate.StartsWith($runner,[StringComparison]::OrdinalIgnoreCase) -or
      !(Test-Path -LiteralPath $candidate -PathType Container)) {
    throw 'Existing QA data must be a dedicated runner temp directory'
  }
  $candidate
}
# The CI runner does not expose Compose's button semantics through UIA.
# Observe actual keyboard focus and send real keys to the owned foreground window.
function Wait-SetupFocus([string]$Name, [string]$Log) {
  $deadline = [DateTime]::UtcNow.AddSeconds(35)
  while ([DateTime]::UtcNow -lt $deadline) {
    if (Test-Path -LiteralPath $Log) {
      $last = Get-Content -LiteralPath $Log -Tail 1
      if ($last -eq $Name) { Write-Host "PASS: observed actual setup focus '$Name'"; return }
    }
    Start-Sleep -Milliseconds 200
  }
  throw "Expected focused setup control '$Name' was not observed"
}
function Send-OwnedSetupKey([string]$Key, [IntPtr]$Main, [int[]]$Ids) {
  Add-Type -AssemblyName System.Windows.Forms
  if (![NooirWindowProbe]::FocusOwned($Main,$Ids)) { throw 'Refusing to send keys to unrelated foreground window' }
  [System.Windows.Forms.SendKeys]::SendWait($Key)
}
# Only the isolated packaged QA instance may receive synthetic writes.
if ($SeedManagedPersistence -or $VerifyManagedPersistence) {
  if (!$RequireManagedBackend -or !$ExistingQaDataDir -or $env:MIHONNOOIR_PATCHED_BACKEND_QA -ne '1' -or
      ($SeedManagedPersistence -and $VerifyManagedPersistence) -or ($SeedManagedPersistence -and !$InstallManagedBackend)) {
    throw 'Persistence probes require the isolated owned patched QA launcher and explicit phase'
  }
}
function Invoke-ManagedQaGraphql([string]$Query) {
  $data = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:4567/api/graphql' -ContentType 'application/json' -Body (@{query=$Query} | ConvertTo-Json -Compress) -TimeoutSec 30
  if ($data.errors -or !$data.data) { throw ('Synthetic GraphQL request failed: ' + ($data.errors | ConvertTo-Json -Depth 6 -Compress)) }
  return $data.data
}
function Assert-OwnedQaListener($Launcher) {
  $listeners = @(Get-NetTCPConnection -LocalAddress '127.0.0.1' -LocalPort 4567 -State Listen -ErrorAction Stop)
  if ($listeners.Count -ne 1) { throw 'Expected exactly one loopback test listener' }
  $server = Get-CimInstance Win32_Process -Filter "ProcessId=$($listeners[0].OwningProcess)"
  $parents = @(Get-NooirOwnedProcessIds ([int]$Launcher.Id))
  if (!$server -or $parents -notcontains [int]$server.ParentProcessId) { throw 'Refusing writes to a backend not owned by the test launcher' }
}
function Test-PackagedPersistence([string]$FixtureDataRoot, [bool]$Seed) {
  $title = 'Nooir Packaged Persistence Contract'
  $state = Join-Path $FixtureDataRoot 'packaged-persistence.json'
  Write-Host "Packaged persistence phase: $(if ($Seed) { 'seed' } else { 'verify read-only restart' })"
  if ($Seed) {
    if (Test-Path -LiteralPath $state) { throw 'Persistence seed must be fresh' }
    $discovered = Invoke-ManagedQaGraphql ('mutation { fetchSourceManga(input: { source: "0", type: SEARCH, page: 1, query: "'+$title+'" }) { mangas { id title } } }')
    $discoveredMatches = @($discovered.fetchSourceManga.mangas | Where-Object { $_.title -eq $title })
    if ($discoveredMatches.Count -ne 1 -or [int]$discoveredMatches[0].id -le 0) { throw 'Synthetic local manga not found exactly once' }
    $mid = [int]$discoveredMatches[0].id
    $refresh = Invoke-ManagedQaGraphql ('mutation { fetchMangaAndChapters(input: { id: '+$mid+', fetchManga: true, fetchChapters: true }) { manga { id } } }')
    if ([int]$refresh.fetchMangaAndChapters.manga.id -ne $mid) { throw 'Manga refresh identity mismatch' }
    $added = Invoke-ManagedQaGraphql ('mutation { updateManga(input: { id: '+$mid+', patch: { inLibrary: true } }) { manga { id inLibrary } } }')
    if (!$added.updateManga.manga.inLibrary -or [int]$added.updateManga.manga.id -ne $mid) { throw 'Library seed rejected' }
    $manga = Invoke-ManagedQaGraphql ('{ manga(id: '+$mid+') { id chapters { nodes { id } } } }')
    $chapters = @($manga.manga.chapters.nodes)
    if ($chapters.Count -ne 2) { throw 'Expected two synthetic chapters' }
    $cid = [int]$chapters[0].id
    if ($cid -le 0) { throw 'Invalid chapter identity' }
    $flags = Invoke-ManagedQaGraphql ('mutation { updateChapters(input: { ids: ['+$cid+'], patch: { isBookmarked: true } }) { chapters { id mangaId isBookmarked } } }')
    $changed = @($flags.updateChapters.chapters)
    if ($changed.Count -ne 1 -or [int]$changed[0].id -ne $cid -or [int]$changed[0].mangaId -ne $mid -or !$changed[0].isBookmarked) { throw 'Bookmark seed rejected' }
    $opened = Invoke-ManagedQaGraphql ('mutation { fetchChapterPages(input: { chapterId: '+$cid+' }) { pages chapter { id mangaId pageCount lastPageRead } syncConflict { deviceName remotePage } } }')
    if ($opened.fetchChapterPages.syncConflict -or [int]$opened.fetchChapterPages.chapter.id -ne $cid -or [int]$opened.fetchChapterPages.chapter.mangaId -ne $mid -or [int]$opened.fetchChapterPages.chapter.pageCount -ne 2 -or @($opened.fetchChapterPages.pages).Count -ne 2) { throw 'Synthetic chapter did not open with exactly two pages' }
    $saved = Invoke-ManagedQaGraphql ('mutation { updateChapter(input: { id: '+$cid+', patch: { lastPageRead: 1 } }) { chapter { id mangaId lastPageRead } } }')
    if ([int]$saved.updateChapter.chapter.id -ne $cid -or [int]$saved.updateChapter.chapter.mangaId -ne $mid -or [int]$saved.updateChapter.chapter.lastPageRead -ne 1) { throw 'Progress seed rejected' }
  } else {
    if (!(Test-Path -LiteralPath $state)) { throw 'Missing original synthetic identity evidence' }
    $original = Get-Content -LiteralPath $state -Raw | ConvertFrom-Json
    $mid = [int]$original.mangaId
    $cid = [int]$original.chapterId
    if ($mid -le 0 -or $cid -le 0) { throw 'Invalid saved synthetic identity' }
  }
  # Read back, without mutation on the restart phase. A later write must not hide lost progress.
  $snapshot = Invoke-ManagedQaGraphql ('{ manga(id: '+$mid+') { id title inLibrary chapters { nodes { id isBookmarked lastPageRead } } } }')
  $rows = @($snapshot.manga.chapters.nodes | Where-Object { [int]$_.id -eq $cid })
  if ([int]$snapshot.manga.id -ne $mid -or $snapshot.manga.title -ne $title -or !$snapshot.manga.inLibrary -or $rows.Count -ne 1 -or !$rows[0].isBookmarked -or $null -eq $rows[0].lastPageRead -or [int]$rows[0].lastPageRead -ne 1) {
    throw ('Synthetic persistence contract failed: ' + ($snapshot | ConvertTo-Json -Depth 8 -Compress))
  }
  if ($Seed) {
    @{mangaId=$mid;chapterId=$cid;lastPageRead=1;bookmarked=$true} | ConvertTo-Json | Set-Content -LiteralPath $state
    $proof = "PASS: actual packaged managed backend seeded and read back manga=$mid chapter=$cid bookmark=true page=1"
    Set-Content -LiteralPath (Join-Path $FixtureDataRoot 'persistence-seed-proof.txt') -Value $proof
    Write-Host $proof
  } else {
    $proof = "PASS: actual packaged managed backend preserved manga=$mid chapter=$cid bookmark=true page=1 across restart"
    Set-Content -LiteralPath (Join-Path $FixtureDataRoot 'persistence-restart-proof.txt') -Value $proof
    Write-Host $proof
  }
}
$oldHome = $env:MIHONNOOIR_DATA_DIR
$oldFocusLog = $env:MIHONNOOIR_SETUP_FOCUS_LOG
$process = $null
try {
  $env:MIHONNOOIR_DATA_DIR = $qaHome
  if ($InstallManagedBackend -or $CancelManagedSetup) {
    $env:MIHONNOOIR_SETUP_FOCUS_LOG = Join-Path $qaHome "setup-focus.log"
    Remove-Item -LiteralPath $env:MIHONNOOIR_SETUP_FOCUS_LOG -ErrorAction SilentlyContinue
  }
  $process = Start-Process -FilePath $exe -WorkingDirectory (Split-Path $exe) -PassThru
  $deadline = [DateTime]::UtcNow.AddSeconds(90)
  $handle = [IntPtr]::Zero
  while ([DateTime]::UtcNow -lt $deadline) {
    $process.Refresh()
    if ($process.HasExited) { throw "Launcher exited before its window appeared: $($process.ExitCode)" }
    # A native launcher can host the JVM itself or start a child.
    # Inspect only the freshly started process and its verified descendants.
    $ownedIds = @(Get-NooirOwnedProcessIds ([int]$process.Id))
    $handle = [NooirWindowProbe]::Find([int[]]$ownedIds, $ExpectedTitle)
    if ($handle -ne [IntPtr]::Zero) { break }
    Start-Sleep -Milliseconds 500
  }
  if ($handle -eq [IntPtr]::Zero) {
    Write-Host "Owned launcher PID: $($process.Id), .NET title: $($process.MainWindowTitle)"
    throw 'No visible expected native window owned by the packaged launcher was found'
  }
  Write-Host 'PASS: actual Windows launcher owns visible MihonNooir main window'
  if ($FixtureLog) {
    # Require successful packaged-app requests before closing the real window.
    # This is a loopback fixture, not a real third-party source acceptance test.
    $ready = $false
    $deadline = [DateTime]::UtcNow.AddSeconds(60)
    while ([DateTime]::UtcNow -lt $deadline) {
      $process.Refresh()
      if ($process.HasExited) { throw 'Packaged launcher exited before library load' }
      $lines = @(Get-Content -LiteralPath $FixtureLog -ErrorAction Stop)
      if ($lines -contains 'REJECTED_OPERATION') { throw 'Unexpected fixture operation' }
      if (($lines -contains 'STARTUP_LIBRARY_OK') -and ($lines -contains 'LIBRARY_OK') -and
          (@($lines | Where-Object { $_ -match '^COVER_OK ' }).Count -ge 4)) {
        $ready = $true
        break
      }
      Start-Sleep -Milliseconds 500
    }
    if (!$ready) { throw 'Packaged app did not load the synthetic library and covers' }
    Write-Host 'PASS: packaged Windows Compose app connected to the isolated fixture and loaded library covers'
  }
  if ($InstallManagedBackend -or $CancelManagedSetup) {
    if ($InstallManagedBackend -and (!$RequireManagedBackend -or $CancelManagedSetup)) { throw 'Confirmed setup requires separate managed-backend verification' }
    if ($CancelManagedSetup -and $RequireManagedBackend) { throw 'Cancellation must not expect a running backend' }
    $cacheJar = Join-Path $qaHome 'server-cache/nooir-owned-upload-qa/Suwayomi-Server-v2.4.2366.jar'
    if (Test-Path -LiteralPath $cacheJar) { throw 'Fresh setup test requires an empty patched cache' }
    $ownedIds = @(Get-NooirOwnedProcessIds ([int]$process.Id))
    $focusLog = Join-Path $qaHome 'setup-focus.log'
    Wait-SetupFocus 'install' $focusLog
    Send-OwnedSetupKey ' ' $handle $ownedIds
    Wait-SetupFocus 'cancel' $focusLog
    if ($CancelManagedSetup) {
      Send-OwnedSetupKey '{ESC}' $handle $ownedIds
      $deadline = [DateTime]::UtcNow.AddSeconds(15)
      while ((@(Get-Content -LiteralPath $focusLog) -notcontains 'dismissed') -and [DateTime]::UtcNow -lt $deadline) { Start-Sleep -Milliseconds 200 }
      if (@(Get-Content -LiteralPath $focusLog) -notcontains 'dismissed') { throw 'Setup dialog did not report actual dismissal' }
      if ((Test-Path -LiteralPath $cacheJar) -or (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue)) {
        throw 'Cancelling setup unexpectedly installed or started the server'
      }
      Write-Host 'PASS: actual dismissal left the fresh cache and port untouched'
    } else {
      for ($i = 0; $i -lt 4; $i++) {
        Send-OwnedSetupKey '{TAB}' $handle $ownedIds
        Start-Sleep -Milliseconds 500
        if ((Get-Content -LiteralPath $focusLog -Tail 1) -eq 'confirm') { break }
      }
      Wait-SetupFocus 'confirm' $focusLog
      Send-OwnedSetupKey ' ' $handle $ownedIds
    }
  }
  if ($RequireManagedBackend) {
    $ready = $false
    $deadline = [DateTime]::UtcNow.AddSeconds(150)
    while ([DateTime]::UtcNow -lt $deadline) {
      $process.Refresh()
      if ($process.HasExited) { throw 'Packaged launcher exited before managed backend startup' }
      try {
        $result = Invoke-RestMethod -Method Post -Uri 'http://127.0.0.1:4567/api/graphql' -ContentType 'application/json' -Body '{"query":"{ sources(first: 1) { nodes { id } } }"}' -TimeoutSec 3
        $serverLog = Join-Path $qaHome 'managed-suwayomi/server-output.log'
        if (!$result.errors -and $null -ne $result.data.sources.nodes -and (Test-Path -LiteralPath $serverLog)) { $ready = $true; break }
      } catch {}
      Start-Sleep -Milliseconds 500
    }
    if (!$ready) { throw 'Verified patched managed backend did not become ready' }
    if ($InstallManagedBackend) {
      if (!(Test-Path -LiteralPath $cacheJar)) { throw 'Confirmed setup did not install the verified JAR' }
      Write-Host 'PASS: confirmed fresh packaged setup started its verified backend'
    } else { Write-Host 'PASS: actual packaged Compose app started its cached patched backend' }
  }
  if ($SeedManagedPersistence -or $VerifyManagedPersistence) {
    Assert-OwnedQaListener $process
    Test-PackagedPersistence $qaHome ([bool]$SeedManagedPersistence)
  }
  if (![NooirWindowProbe]::Close($handle)) { throw 'WM_CLOSE to owned window failed' }
  # Match the opt-in manager's 60-second graceful deadline plus bounded cleanup.
  $closeTimeoutMs = if ($RequireManagedBackend -and $env:MIHONNOOIR_PATCHED_BACKEND_QA -eq '1') { 85000 } else { 15000 }
  $closeWatch = [Diagnostics.Stopwatch]::StartNew()
  if (!$process.WaitForExit($closeTimeoutMs)) {
    $log = Join-Path $qaHome 'managed-suwayomi/server-output.log'
    if (Test-Path -LiteralPath $log) { Get-Content -LiteralPath $log -Tail 80 | Write-Host }
    throw "Owned launcher failed to exit after normal close ($closeTimeoutMs ms)"
  }
  Write-Host "Owned launcher close elapsed $($closeWatch.ElapsedMilliseconds) ms"
  if ($process.ExitCode -ne 0) { throw "Launcher exited with $($process.ExitCode)" }
  if ($RequireManagedBackend) {
    $deadline = [DateTime]::UtcNow.AddSeconds(25)
    while ((Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue) -and [DateTime]::UtcNow -lt $deadline) { Start-Sleep -Milliseconds 250 }
    if (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue) { throw 'Managed backend listener survived normal app close' }
    Write-Host 'PASS: packaged app released its managed backend listener'
  }
  if ($CancelManagedSetup) {
    if ((Test-Path -LiteralPath $cacheJar) -or (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue)) { throw 'Cancelled setup changed state after window close' }
    Write-Host 'PASS: cancelled setup closed normally without installing or starting a backend'
  }
  Write-Host 'PASS: actual packaged Windows EXE launched and closed normally'
} finally {
  if ($null -ne $process) {
    $process.Refresh()
    if (!$process.HasExited) { $process.Kill($true); $process.WaitForExit(5000) | Out-Null }
    $process.Dispose()
  }
  $env:MIHONNOOIR_DATA_DIR = $oldHome
  $env:MIHONNOOIR_SETUP_FOCUS_LOG = $oldFocusLog
  if ($ownsData -and (Test-Path -LiteralPath $qaHome)) { Remove-Item -LiteralPath $qaHome -Recurse -Force }
}
