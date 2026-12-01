param([Parameter(Mandatory=$true)][string]$ExePath, [string]$ExistingQaDataDir,
  [string]$ExpectedTitle = 'MihonNooir — Desktop preview', [string]$FixtureLog, [switch]$RequireManagedBackend, [switch]$InstallManagedBackend, [switch]$CancelManagedSetup)
$ErrorActionPreference = 'Stop'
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
    # Only inspect the freshly started process and its direct children.
    $ownedIds = @([int]$process.Id)
    $ownedIds += @(Get-CimInstance Win32_Process -Filter "ParentProcessId=$($process.Id)" | ForEach-Object { [int]$_.ProcessId })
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
    $ownedIds = @([int]$process.Id)
    $ownedIds += @(Get-CimInstance Win32_Process -Filter "ParentProcessId=$($process.Id)" | ForEach-Object { [int]$_.ProcessId })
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
