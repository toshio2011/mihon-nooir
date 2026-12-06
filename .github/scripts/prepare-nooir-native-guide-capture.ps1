param([Parameter(Mandatory=$true)][string]$Verifier,[Parameter(Mandatory=$true)][string]$Output)
$ErrorActionPreference='Stop'
$source=Get-Content -LiteralPath $Verifier -Raw
$anchor='  if (![NooirWindowProbe]::Close($handle)) { throw ''WM_CLOSE to owned window failed'' }'
if (($source.Split([string[]]@($anchor),[StringSplitOptions]::None)).Count -ne 2) { throw 'Native capture insertion anchor changed' }
$insertion=@'
  if (!$FixtureLog) { throw 'Screenshot requires synthetic fixture' }
  if (![NooirWindowProbe]::FocusOwned($handle,[int[]]$ownedIds)) { throw 'Cannot focus owned app' }
  Add-Type -AssemblyName System.Drawing
  Add-Type -AssemblyName System.Windows.Forms
  Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public static class NooirCaptureBounds {
  [StructLayout(LayoutKind.Sequential)] public struct RECT { public int Left,Top,Right,Bottom; }
  [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr hwnd,out RECT rect);
  [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
}
"@
  Start-Sleep -Milliseconds 800
  if ([NooirCaptureBounds]::GetForegroundWindow() -ne $handle) { throw 'Owned main window not foreground' }
  $rect=[NooirCaptureBounds+RECT]::new()
  if (![NooirCaptureBounds]::GetWindowRect($handle,[ref]$rect)) { throw 'No window bounds' }
  $w=$rect.Right-$rect.Left; $h=$rect.Bottom-$rect.Top
  if ($w -lt 500 -or $h -lt 300 -or $w -gt 4000 -or $h -gt 3000) { throw 'Invalid capture bounds' }
  $screen=[System.Windows.Forms.SystemInformation]::VirtualScreen
  if (!$screen.Contains([System.Drawing.Rectangle]::new($rect.Left,$rect.Top,$w,$h))) { throw 'App window is not fully visible' }
  $bitmap=[System.Drawing.Bitmap]::new($w,$h)
  $graphics=[System.Drawing.Graphics]::FromImage($bitmap)
  try {
    $graphics.CopyFromScreen($rect.Left,$rect.Top,0,0,$bitmap.Size)
    $bitmap.Save((Join-Path $env:NOOIR_CAPTURE_OUT 'nooir-hub-native-library.png'),[System.Drawing.Imaging.ImageFormat]::Png)
  } finally { $graphics.Dispose(); $bitmap.Dispose() }
  Write-Host 'PASS: captured real accepted Windows app window with synthetic library'
'@
$source=$source.Replace($anchor,$insertion+[Environment]::NewLine+$anchor)
Set-Content -LiteralPath $Output -Value $source -Encoding utf8NoBOM
