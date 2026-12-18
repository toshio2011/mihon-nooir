# Disposable packaging and lifecycle probe; installation restricted to GitHub-hosted CI.
param([Parameter(Mandatory=$true)][string]$JdkHome)
if ($env:GITHUB_ACTIONS -ne 'true' -or $env:RUNNER_ENVIRONMENT -ne 'github-hosted') { throw 'Disposable hosted CI required' }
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
    public static void main(String[] args) throws InterruptedException { Thread.sleep(Long.MAX_VALUE); }
}
'@ | Set-Content -LiteralPath $source -Encoding ASCII
    Invoke-Checked $javac @('-d',$classes,$source)
    Invoke-Checked $jar @('--create','--file',(Join-Path $inputDir 'probe.jar'),'-C',$classes,'.')
    $resources = Join-Path $root 'resources'
    New-Item -ItemType Directory -Path $resources | Out-Null
    $archive = Join-Path $root 'nssm.zip'
    Invoke-WebRequest -UseBasicParsing -Uri 'https://nssm.cc/ci/nssm-2.24-101-g897c7ad.zip' -OutFile $archive
    $expected = '99F5045FFFBFFB745D67FE3A065A953C4A3D9C253B868892D9B685B0EE7D07B8'
    if ((Get-FileHash -LiteralPath $archive -Algorithm SHA256).Hash -ne $expected) { throw 'NSSM archive checksum mismatch' }
    Expand-Archive -LiteralPath $archive -DestinationPath (Join-Path $root 'nssm')
    Copy-Item -LiteralPath (Join-Path $root 'nssm/nssm-2.24-101-g897c7ad/win64/nssm.exe') -Destination (Join-Path $resources 'service-installer.exe')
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
    $serviceName = $null
    foreach ($table in @('ServiceInstall','ServiceControl')) {
        $sql = 'SELECT * FROM `' + $table + '`'
        $view = $db.GetType().InvokeMember('OpenView','InvokeMethod',$null,$db,@($sql))
        $view.GetType().InvokeMember('Execute','InvokeMethod',$null,$view,$null) | Out-Null
        $record = $view.GetType().InvokeMember('Fetch','InvokeMethod',$null,$view,$null)
        if ($null -eq $record) { throw "Missing rows in $table" }
        if ($table -eq 'ServiceInstall') {
            # ServiceInstall schema: primary key, then Name.
            $serviceName = $record.GetType().InvokeMember('StringData','GetProperty',$null,$record,@(2))
        }
        $view.GetType().InvokeMember('Close','InvokeMethod',$null,$view,$null) | Out-Null
        [void][Runtime.InteropServices.Marshal]::ReleaseComObject($record)
        [void][Runtime.InteropServices.Marshal]::ReleaseComObject($view)
    }
    [void][Runtime.InteropServices.Marshal]::ReleaseComObject($db)
    [void][Runtime.InteropServices.Marshal]::ReleaseComObject($installer)
    if ([string]::IsNullOrWhiteSpace($serviceName) -or $serviceName -notmatch 'Nooir') { throw 'Unexpected probe service name' }
    if (Get-Service -Name $serviceName -ErrorAction SilentlyContinue) { throw 'Probe service already exists' }
    $msi = $msis[0].FullName
    function Invoke-Msi([string]$Mode) {
        $p = Start-Process -FilePath msiexec.exe -ArgumentList "$Mode `"$msi`" /qn /norestart" -Wait -PassThru
        if ($p.ExitCode -ne 0) { throw "MSI $Mode failed: $($p.ExitCode)" }
    }
    try {
        Invoke-Msi '/i'
        $service = Get-Service -Name $serviceName -ErrorAction Stop
        if ($service.Status -ne 'Running') { Start-Service -Name $serviceName }
        $service.WaitForStatus('Running',[TimeSpan]::FromSeconds(30))
        Start-Sleep -Seconds 5
        $service.Refresh()
        if ($service.Status -ne 'Running') { throw 'Service did not remain running' }
        Stop-Service -Name $serviceName
        $service.WaitForStatus('Stopped',[TimeSpan]::FromSeconds(30))
        Start-Service -Name $serviceName
        $service.WaitForStatus('Running',[TimeSpan]::FromSeconds(30))
    } finally {
        Invoke-Msi '/x'
    }
    if (Get-Service -Name $serviceName -ErrorAction SilentlyContinue) { throw 'Service remained after uninstall' }
    Write-Output 'PASS: checksum-verified wrapper MSI install, start, stop, restart and uninstall.'
} finally {
    Remove-Item -LiteralPath $root -Recurse -Force
}
