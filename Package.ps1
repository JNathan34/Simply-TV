#Requires -Version 7.4
[CmdletBinding()]
param([switch]$UseBuild,[string]$Tour)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
Set-Location -LiteralPath $PSScriptRoot
if (-not $UseBuild) {
    ./checks/TestHome.ps1
    ./checks/TestSearch.ps1
    ./Build.ps1
    ./BuildHelper.ps1
    dotnet publish installer/Simply-TV-Setup.csproj -c Release -r win-x64 -o build/installer --verbosity quiet
}
. "$PSScriptRoot/Dependencies.ps1"
Set-SimplyAndroidTools
$out = Join-Path $PSScriptRoot 'build/release'
$exe = Join-Path $PSScriptRoot 'build/installer/Simply-TV-Setup.exe'
$main = Join-Path $PSScriptRoot 'build/Simply-TV.apk'
$helper = Join-Path $PSScriptRoot 'build/key/Simply-TV-Home-Button.apk'
$expected = @('Simply-TV.apk','Simply-TV-Home-Button.apk','Simply-TV-Setup.exe','Simply-TV-Portable.zip')
if ($Tour) {
    $video = Get-Item -LiteralPath $Tour
    if ($video.Extension -ne '.mp4' -or !$video.Length) {throw 'Specify a reviewed MP4 of the offline preview.'}
    $expected += 'Simply-TV-tour.mp4'
}
$stage = New-Item -ItemType Directory -Path (Join-Path $PSScriptRoot ('build/portable-'+[guid]::NewGuid().ToString('N')))
New-Item -ItemType Directory -Force -Path $out | Out-Null
if ((Get-Item -LiteralPath $out).LinkType) { throw 'Use a regular release directory.' }
$unexpected=Get-ChildItem -LiteralPath $out -Force | Where-Object {$_.Name -notin $expected -and $_.Name -ne 'SHA256SUMS.txt'}
if ($unexpected) {throw 'Unexpected release files. Choose a clean build/release directory.'}

function Write-SimplyText([string]$Path,[string]$Value) {
    [IO.File]::WriteAllText($Path, (($Value -replace "\r\n","`n").TrimEnd()+"`n"),[Text.UTF8Encoding]::new($false))
}
function Write-SimplyChecksums([string]$Folder,[string[]]$Files) {
    $lines = foreach ($name in $Files | Sort-Object) {
        $digest=(Get-FileHash -LiteralPath (Join-Path $Folder $name) -Algorithm SHA256).Hash.ToLowerInvariant()
        "$digest  $name"
    }
    Write-SimplyText (Join-Path $Folder 'SHA256SUMS.txt') ($lines -join "`n")
}

# Reject stale embedded APKs before publishing a single byte.
$probe = Join-Path $PSScriptRoot 'build/payload-check.txt'
$test = Start-Process -FilePath $exe -WindowStyle Hidden -Wait -PassThru -ArgumentList '--self-test' -RedirectStandardOutput $probe
if ($test.ExitCode) {throw "Setup self-test failed ($($test.ExitCode))."}
$contents = Get-Content -LiteralPath $probe
$cert=''
foreach ($path in @($main,$helper)) {
    $name=Split-Path -Leaf $path
    $hash=(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash
    if ($contents -notcontains "$name $hash") {throw "Republish the installer to embed the current $name."}
    $signer= & "$j/java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt/lib/apksigner.jar" verify --print-certs $path |
        Where-Object {$_ -match '^Signer #1 certificate SHA-256 digest: [0-9a-f]{64}$'}
    if (!$signer -or ($cert -and $signer -ne $cert)) {throw 'APK signing certificates must match.'}
    $cert=$signer
    Copy-Item -LiteralPath $path -Destination $stage.FullName
    Copy-Item -LiteralPath $path -Destination $out -Force
}
Copy-Item -LiteralPath $exe -Destination $out -Force
if($Tour){Copy-Item -LiteralPath $video.FullName -Destination "$out/Simply-TV-tour.mp4" -Force}

$repo='https://github.com/JNathan34/Simply-TV/blob/main/'
$docs=$repo+'docs/'
$guide=Get-Content -LiteralPath docs/INSTALL.md -Raw
$guide=$guide -replace '\]\((?=[A-Z]+\.md)',"]($docs"
$guide=$guide.Replace('](../PRIVACY.md)','](PRIVACY.md)')
$guide=$guide -replace 'src="images/', 'src="https://raw.githubusercontent.com/JNathan34/Simply-TV/main/docs/images/'
Write-SimplyText "$($stage.FullName)/INSTALL.md" $guide
Write-SimplyText "$($stage.FullName)/setup.sh" (Get-Content -LiteralPath installer/setup.sh -Raw)
Write-SimplyText "$($stage.FullName)/START-HERE.txt" @'
SIMPLY TV     /     Fire TV setup

Windows
Get Simply-TV-Setup.exe from https://github.com/JNathan34/Simply-TV/releases/latest
On your TV, switch on ADB Debugging in My Fire TV > Developer Options.
Enter the TV IP address from My Fire TV > About > Network and click Install.
Keep the Home option checked to enable and test the Home button shortcut.

Mac and Linux
Install Android Platform Tools and check that adb is on your PATH.
Extract this folder, open Terminal here and run
    sh setup.sh
Choose y for the Home shortcut. Choose Allow on the TV for your own computer.
To disable the shortcut later, run
    sh setup.sh restore

After setup
Turn ADB Debugging off. Tap Menu on the top bar to choose services and edit Home.
See INSTALL.md for help, manual steps and how the accessibility helper works.
Google profile setup is optional and currently uses the Windows installer.
'@
foreach ($file in @('NOTICE.md','PRIVACY.md')) {
    $document=Get-Content -LiteralPath $file -Raw
    $document=$document -replace '\]\((?=(assets|checks|docs)/)',"]($repo"
    $document=$document.Replace('/blob/main/checks/preview)', '/tree/main/checks/preview)')
    Write-SimplyText (Join-Path $stage.FullName $file) $document
}
$inner=@('Simply-TV.apk','Simply-TV-Home-Button.apk','setup.sh','INSTALL.md','START-HERE.txt','NOTICE.md','PRIVACY.md')
Write-SimplyChecksums $stage.FullName $inner
$bundle=Join-Path $out 'Simply-TV-Portable.zip'
$stream=[IO.File]::Open($bundle,[IO.FileMode]::Create)
try{
    $zip=[IO.Compression.ZipArchive]::new($stream,[IO.Compression.ZipArchiveMode]::Create)
    try{
        foreach($name in ($inner + 'SHA256SUMS.txt')){
            [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,(Join-Path $stage.FullName $name),$name) | Out-Null
        }
    }finally{$zip.Dispose()}
}finally{$stream.Dispose()}
Write-SimplyChecksums $out $expected
Get-Content -LiteralPath "$out/SHA256SUMS.txt"
Write-Output 'Packaged in build/release. No network publication performed.'
