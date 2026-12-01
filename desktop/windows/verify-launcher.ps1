param([Parameter(Mandatory=$true)][string]$ExePath, [string]$ExistingQaDataDir,
  [string]$ExpectedTitle = 'MihonNooir — Desktop preview', [string]$FixtureLog, [switch]$RequireManagedBackend, [switch]$InstallManagedBackend)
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
# Exact accessible names and process ownership, not guessed screen coordinates.
# This is opt-in QA only. If accessibility cannot expose the button, fail
# explicitly rather than bypassing the user's consent flow.
function Invoke-OwnedSetupButton([string]$Name, [int[]]$OwnedIds) {
  Add-Type -AssemblyName UIAutomationClient
  Add-Type -AssemblyName UIAutomationTypes
  $deadline = [DateTime]::UtcNow.AddSeconds(45)
  $nameCondition = [System.Windows.Automation.PropertyCondition]::new(
    [System.Windows.Automation.AutomationElement]::NameProperty, $Name)
  $buttonCondition = [System.Windows.Automation.PropertyCondition]::new(
    [System.Windows.Automation.AutomationElement]::ControlTypeProperty,
    [System.Windows.Automation.ControlType]::Button)
  $condition = [System.Windows.Automation.AndCondition]::new($nameCondition,$buttonCondition)
  while ([DateTime]::UtcNow -lt $deadline) {
    $windows = [System.Windows.Automation.AutomationElement]::RootElement.FindAll(
      [System.Windows.Automation.TreeScope]::Children,
      [System.Windows.Automation.Condition]::TrueCondition)
    foreach ($window in $windows) {
      try {
        if ($OwnedIds -notcontains $window.Current.ProcessId) { continue }
        $button = $window.FindFirst([System.Windows.Automation.TreeScope]::Descendants,$condition)
        if ($null -eq $button -or !$button.Current.IsEnabled) { continue }
        $pattern = $null
        if ($button.TryGetCurrentPattern([System.Windows.Automation.InvokePattern]::Pattern,[ref]$pattern)) {
          ([System.Windows.Automation.InvokePattern]$pattern).Invoke()
          Write-Host "PASS: invoked owned accessible setup button '$Name'"
          return
        }
      } catch [System.Windows.Automation.ElementNotAvailableException] {}
    }
    Start-Sleep -Milliseconds 500
  }
  throw "Owned Compose setup button '$Name' was not available through UI Automation"
}
$oldHome = $env:MIHONNOOIR_DATA_DIR
$process = $null
try {
  $env:MIHONNOOIR_DATA_DIR = $qaHome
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
  if ($InstallManagedBackend) {
    if (!$RequireManagedBackend) { throw 'Setup acceptance requires managed-backend verification' }
    $cacheJar = Join-Path $qaHome 'server-cache/nooir-owned-upload-qa/Suwayomi-Server-v2.4.2366.jar'
    if (Test-Path -LiteralPath $cacheJar) { throw 'Fresh setup test requires an empty patched cache' }
    $ownedIds = @([int]$process.Id)
    $ownedIds += @(Get-CimInstance Win32_Process -Filter "ParentProcessId=$($process.Id)" | ForEach-Object { [int]$_.ProcessId })
    Invoke-OwnedSetupButton 'Install test reading service' $ownedIds
    Invoke-OwnedSetupButton 'Cancel' $ownedIds
    if ((Test-Path -LiteralPath $cacheJar) -or (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue)) {
      throw 'Cancelling setup unexpectedly installed or started the server'
    }
    Write-Host 'PASS: cancellation left the fresh cache and port untouched'
    Invoke-OwnedSetupButton 'Install test reading service' $ownedIds
    Invoke-OwnedSetupButton 'Verify, install & start' $ownedIds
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
  if (!$process.WaitForExit(15000)) { throw 'Owned launcher failed to exit after normal close' }
  if ($process.ExitCode -ne 0) { throw "Launcher exited with $($process.ExitCode)" }
  if ($RequireManagedBackend) {
    $deadline = [DateTime]::UtcNow.AddSeconds(25)
    while ((Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue) -and [DateTime]::UtcNow -lt $deadline) { Start-Sleep -Milliseconds 250 }
    if (Get-NetTCPConnection -LocalPort 4567 -State Listen -ErrorAction SilentlyContinue) { throw 'Managed backend listener survived normal app close' }
    Write-Host 'PASS: packaged app released its managed backend listener'
  }
  Write-Host 'PASS: actual packaged Windows EXE launched and closed normally'
} finally {
  if ($null -ne $process) {
    $process.Refresh()
    if (!$process.HasExited) { $process.Kill($true); $process.WaitForExit(5000) | Out-Null }
    $process.Dispose()
  }
  $env:MIHONNOOIR_DATA_DIR = $oldHome
  if ($ownsData -and (Test-Path -LiteralPath $qaHome)) { Remove-Item -LiteralPath $qaHome -Recurse -Force }
}
