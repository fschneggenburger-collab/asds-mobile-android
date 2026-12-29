#requires -Version 7.2
[CmdletBinding(DefaultParameterSetName='Check')]
param(
    [Parameter(Mandatory)][string]$UnsignedApk,
    [Parameter(Mandatory)][ValidatePattern('^[0-9a-fA-F]{64}$')][string]$ApprovedSha256,
    [Parameter(ParameterSetName='Check',Mandatory)][string]$TestSignedApk,
    [Parameter(ParameterSetName='Release',Mandatory)][switch]$SignRelease,
    [Parameter(ParameterSetName='Release',Mandatory)][switch]$Approved,
    [Parameter(ParameterSetName='Release',Mandatory)][string]$OutputApk
)
Set-StrictMode -Version Latest
$ErrorActionPreference='Stop'
$expected='106587de57eeae1390b0d8b70ff2155c2eb43b874645f91e95c524adabcceb1b'
$tools=Join-Path $env:ANDROID_HOME 'build-tools/35.0.0'
$java=Join-Path $env:JAVA_HOME 'bin/java.exe'
$keytool=Join-Path $env:JAVA_HOME 'bin/keytool.exe'
$signer=Join-Path $tools 'lib/apksigner.jar'
$aapt=Join-Path $tools 'aapt.exe'
function Confirm-AsdsPackage([string]$Apk) {
    $data=& $aapt dump badging $Apk
    if ($LASTEXITCODE -ne 0 -or $data[0] -cnotmatch "^package: name='ch\.asds\.mobile' versionCode='221' versionName='2\.2\.0-rc2' "){
        throw 'Falsches Paket oder falsche Version.'
    }
}
function Get-AsdsSigner([string]$Apk) {
    $details=& $java -jar $signer verify --print-certs $Apk
    if ($LASTEXITCODE -ne 0){throw 'Signatur fehlt oder ist ungültig.'}
    $lines=@($details|Where-Object {$_ -match '^Signer #\d+ certificate SHA-256 digest:'})
    if ($lines.Count -ne 1){throw 'Kein eindeutiger Signierer.'}
    return ($lines[0] -split ': ')[-1]
}
function Confirm-AsdsFingerprint([string]$Actual) {
    if ($Actual -notmatch '^[a-f0-9]{64}$' -or $Actual -ne $expected){throw 'Falsches Zertifikat. Kein Update.'}
}
function Confirm-AsdsInput {
    $hash=(Get-FileHash -LiteralPath $UnsignedApk -Algorithm SHA256).Hash
    if ($hash -ne $ApprovedSha256){throw 'Prüfsumme weicht ab.'}
    Confirm-AsdsPackage $UnsignedApk
}
Confirm-AsdsInput
$null=& $java -jar $signer verify $UnsignedApk 2>&1
if ($LASTEXITCODE -eq 0){throw 'APK ist bereits signiert.'}
if ($PSCmdlet.ParameterSetName -eq 'Check') {
    Confirm-AsdsPackage $TestSignedApk
    $actual=Get-AsdsSigner $TestSignedApk
    $rejected=$false
    try {Confirm-AsdsFingerprint $actual} catch {$rejected=$true}
    if (!$rejected){throw 'Testsignatur darf nicht dem Produktivzertifikat entsprechen.'}
    Write-Output 'PASS Paket, Code 221, Version, SHA-256 und Testsignatur erfolgreich geprüft.'
    Write-Output 'PASS Abweichendes Testzertifikat für Produktion abgewiesen. Kein Zugriff auf einen Keystore.'
    return
}
if (!$SignRelease -or !$Approved){throw 'Gesonderte Freigabe fehlt.'}
if ([Console]::IsInputRedirected -or [Console]::IsOutputRedirected){throw 'Interaktive lokale Konsole erforderlich.'}
if (Test-Path -LiteralPath $OutputApk){throw 'Ausgabedatei vorhanden.'}
$store=(Resolve-Path -LiteralPath (Read-Host 'Pfad des Original-Keystores')).Path
$aliasName=Read-Host 'Alias'
if ([string]::IsNullOrWhiteSpace($aliasName)){throw 'Alias fehlt.'}
# Only the native keytool and apksigner prompts handle passwords.
$certFile=Join-Path ([IO.Path]::GetTempPath()) ('asds-public-'+[guid]::NewGuid().ToString('N')+'.der')
try {
    & $keytool -exportcert -keystore $store -alias $aliasName -file $certFile
    if ($LASTEXITCODE -ne 0){throw 'Zertifikat nicht lesbar.'}
    Confirm-AsdsFingerprint (Get-FileHash -LiteralPath $certFile -Algorithm SHA256).Hash
} finally {
    if (Test-Path -LiteralPath $certFile){Remove-Item -LiteralPath $certFile}
}
Confirm-AsdsInput
$pending=([IO.Path]::GetFullPath($OutputApk))+'.unverified-'+[guid]::NewGuid().ToString('N')
& $java -jar $signer sign --ks $store --ks-key-alias $aliasName --v4-signing-enabled false --out $pending $UnsignedApk
if ($LASTEXITCODE -ne 0){throw 'Signierung fehlgeschlagen.'}
Confirm-AsdsFingerprint (Get-AsdsSigner $pending)
Confirm-AsdsPackage $pending
[IO.File]::Move($pending,[IO.Path]::GetFullPath($OutputApk))
Write-Output ('Release SHA-256 '+(Get-FileHash -LiteralPath $OutputApk -Algorithm SHA256).Hash)
