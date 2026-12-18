# Packaging-only probe. Never installs the MSI or starts a privileged service.
param([Parameter(Mandatory=$true)][string]$JdkHome)
$ErrorActionPreference = 'Stop'
if ($env:OS -ne 'Windows_NT') { throw 'Windows required' }
$jdk = (Resolve-Path -LiteralPath $JdkHome).Path
$java = Join-Path $jdk 'bin/java.exe'
$javac = Join-Path $jdk 'bin/javac.exe'
$jar = Join-Path $jdk 'bin/jar.exe'
$jpackage = Join-Path $jdk 'bin/jpackage.exe'
function Invoke-Checked([string]$Exe, [string[]]$Arguments) {
    & $Exe @Arguments
    if ($LASTEXITCODE -ne 0) { throw "$Exe failed: $LASTEXITCODE" }
}
$version = (& $jpackage --version | Out-String).Trim()
if ($LASTEXITCODE -ne 0 -or $version -notmatch '^21(?:\.|$)') { throw 'JDK 21 jpackage required' }
$root = Join-Path ([IO.Path]::GetTempPath()) ('nooir-service-proof-' + [guid]::NewGuid().ToString('N'))
$inputDir = Join-Path $root 'input'
$classes = Join-Path $root 'classes'
$dest = Join-Path $root 'output'
New-Item -ItemType Directory -Path $inputDir,$classes,$dest | Out-Null
try {
    $source = Join-Path $root 'PackagingProbe.java'
    @'
public final class PackagingProbe {
    public static void main(String[] args) {}
}
'@ | Set-Content -LiteralPath $source -Encoding ASCII
    Invoke-Checked $javac @('-d',$classes,$source)
    Invoke-Checked $jar @('--create','--file',(Join-Path $inputDir 'probe.jar'),'-C',$classes,'.')
    # Packaging-only fixture: never execute or distribute this placeholder.
    # Real service wrapper provenance and lifecycle are a separate release gate.
    $resources = Join-Path $root 'resources'
    New-Item -ItemType Directory -Path $resources | Out-Null
    Copy-Item -LiteralPath $java -Destination (Join-Path $resources 'service-installer.exe')
    $properties = Join-Path $root 'service.properties'
    @'
main-jar=probe.jar
main-class=PackagingProbe
launcher-as-service=true
'@ | Set-Content -LiteralPath $properties -Encoding ASCII
    Invoke-Checked $jpackage @('--type','msi','--name','NooirServicePackagingProbe','--app-version','1.0.0','--input',$inputDir,'--main-jar','probe.jar','--main-class','PackagingProbe','--add-launcher',"NooirPolicyProbe=$properties",'--dest',$dest,'--resource-dir',$resources,'--verbose')
    $msis = @(Get-ChildItem -LiteralPath $dest -Filter '*.msi' -File)
    if ($msis.Count -ne 1) { throw 'Expected exactly one probe MSI' }
    # Inspect the MSI database read-only; packaging success alone is insufficient.
    $installer = New-Object -ComObject WindowsInstaller.Installer
    $db = $installer.GetType().InvokeMember('OpenDatabase','InvokeMethod',$null,$installer,@($msis[0].FullName,0))
    foreach ($table in @('ServiceInstall','ServiceControl')) {
        $sql = 'SELECT * FROM `' + $table + '`'
        $view = $db.GetType().InvokeMember('OpenView','InvokeMethod',$null,$db,@($sql))
        $view.GetType().InvokeMember('Execute','InvokeMethod',$null,$view,$null) | Out-Null
        $record = $view.GetType().InvokeMember('Fetch','InvokeMethod',$null,$view,$null)
        if ($null -eq $record) { throw "Missing rows in $table" }
        $view.GetType().InvokeMember('Close','InvokeMethod',$null,$view,$null) | Out-Null
        [void][Runtime.InteropServices.Marshal]::ReleaseComObject($record)
        [void][Runtime.InteropServices.Marshal]::ReleaseComObject($view)
    }
    [void][Runtime.InteropServices.Marshal]::ReleaseComObject($db)
    [void][Runtime.InteropServices.Marshal]::ReleaseComObject($installer)
    Write-Output 'PASS: probe MSI contains service installation and control rows using a nonfunctional fixture; real service wrapper and runtime lifecycle not tested.'
} finally {
    Remove-Item -LiteralPath $root -Recurse -Force
}
