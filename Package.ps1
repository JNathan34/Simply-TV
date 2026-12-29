#Requires -Version 7.4
[CmdletBinding()]
param([switch]$UseBuild,[string]$Tour,[switch]$IncludeViewers)
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
Set-Location -LiteralPath $PSScriptRoot
if (-not $UseBuild) {
    ./checks/TestHome.ps1
    ./checks/TestSearch.ps1
    ./checks/TestDrive.ps1
    ./Build.ps1
    ./BuildHelper.ps1
    dotnet publish installer/Simply-TV-Setup.csproj -c Release -r win-x64 -o build/installer --verbosity quiet
    if ($IncludeViewers) {
        dotnet publish viewers/Simply-TV-Viewers.csproj -c Release -r win-x64 -o build/viewers --verbosity quiet
    }
}
. "$PSScriptRoot/Dependencies.ps1"
Set-SimplyAndroidTools
$out = Join-Path $PSScriptRoot 'build/release'
$exe = Join-Path $PSScriptRoot 'build/installer/Simply-TV-Setup.exe'
$main = Join-Path $PSScriptRoot 'build/Simply-TV.apk'
$helper = Join-Path $PSScriptRoot 'build/key/Simply-TV-Home-Button.apk'
$expected = @('Simply-TV.apk','Simply-TV-Home-Button.apk','Simply-TV-Setup.exe','Simply-TV-Portable.zip','Simply-TV-update.json')
if ($IncludeViewers) { $expected += 'Simply-TV-Viewers.zip' }
if ($Tour) {
    $video = Get-Item -LiteralPath $Tour
    if ($video.Extension -ne '.mp4' -or !$video.Length) {throw 'Specify a reviewed MP4 of the TV interface.'}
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
# Match the signed APK itself, even if -UseBuild is run from a different checkout.
$packageLine = & "$bt/aapt2.exe" dump badging $main | Where-Object {$_ -clike "package: name=*" }
$match = [regex]::Match([string]$packageLine, "^package: name='uk\.plexpoint\.tvhome' versionCode='([0-9]+)' versionName='([0-9]{1,5}\.[0-9]{1,5}\.[0-9]{1,5})'")
$payload = Get-Item -LiteralPath "$out/Simply-TV.apk"
if (!$match.Success -or [long]$match.Groups[1].Value -lt 1 -or [long]$match.Groups[1].Value -gt 2100000000 -or
    $payload.Length -lt 1 -or $payload.Length -gt 96MB) {throw 'Unexpected launcher package, version or size.'}
$update = [ordered]@{
    package = 'uk.plexpoint.tvhome'
    version = $match.Groups[2].Value
    versionCode = [int]$match.Groups[1].Value
    apk = $payload.Name
    bytes = $payload.Length
    sha256 = (Get-FileHash -LiteralPath $payload.FullName -Algorithm SHA256).Hash.ToLowerInvariant()
}
Write-SimplyText "$out/Simply-TV-update.json" ($update | ConvertTo-Json)
Copy-Item -LiteralPath $exe -Destination $out -Force
if($Tour){Copy-Item -LiteralPath $video.FullName -Destination "$out/Simply-TV-tour.mp4" -Force}

$repo='https://github.com/JNathan34/Simply-TV/blob/main/'
$docs=$repo+'docs/'
$guide=Get-Content -LiteralPath docs/INSTALL.md -Raw
$guide=$guide -replace '\]\((?=[A-Z]+\.md)',"]($docs"
$guide=$guide.Replace('](../PRIVACY.md)','](PRIVACY.md)')
$images='https://raw.githubusercontent.com/JNathan34/Simply-TV/main/docs/images/'
$guide=$guide.Replace('src="images/',('src="'+$images)).Replace('](images/',(']('+$images))
Write-SimplyText "$($stage.FullName)/INSTALL.md" $guide
Write-SimplyText "$($stage.FullName)/setup.sh" (Get-Content -LiteralPath installer/setup.sh -Raw)
Write-SimplyText "$($stage.FullName)/START-HERE.txt" @'
SIMPLY TV     /     Fire TV setup

Windows
Get Simply-TV-Setup.exe from https://github.com/JNathan34/Simply-TV/releases/latest
On your TV, switch on ADB Debugging in My Fire TV > Developer Options.
Enter the TV IP address from My Fire TV > About > Network and click Install.
For Home and hold-Menu, tick "Use Home and hold-Menu shortcuts" first.
The optional helper receives keys across apps, checks only Menu and stores none.
Select Restore Home to disable both shortcuts.

Mac and Linux
Install Android Platform Tools and check that adb is on your PATH.
Extract this folder, open Terminal here and run
    sh setup.sh
Choose y for the Home shortcut. Choose Allow on the TV for your own computer.
To disable the shortcut later, run
    sh setup.sh restore

After setup
Turn ADB Debugging off. Tap Menu on the top bar, select the gear and open Home screen.
To check for updates, select Simply TV at the bottom of the quick panel.
See INSTALL.md for help, manual steps and how the accessibility helper works.
Sign in on the TV by scanning the Google QR code with your phone, or continue as a guest.
'@
foreach ($file in @('NOTICE.md','PRIVACY.md')) {
    $document=Get-Content -LiteralPath $file -Raw
    $document=$document -replace '\]\((?=(assets|checks|docs|viewers)/)',"]($repo"
    $document=$document.Replace('/blob/main/checks/preview)', '/tree/main/checks/preview)')
    Write-SimplyText (Join-Path $stage.FullName $file) $document
}
# The portable kit has no copy of the repository's image or source folders.
foreach ($file in 'INSTALL.md','NOTICE.md','PRIVACY.md') {
    $markdown=Get-Content -LiteralPath (Join-Path $stage.FullName $file) -Raw
    foreach ($link in [regex]::Matches($markdown,'(?:\]\(|(?:href|src)=")([^)"]+)')) {
        $target=$link.Groups[1].Value
        if ($target -notmatch '^(https://|#|(?:INSTALL|NOTICE|PRIVACY)\.md(?:#|$))') {
            throw "Unresolved portable link in $file ($target)"
        }
    }
}
$inner=@('Simply-TV.apk','Simply-TV-Home-Button.apk','setup.sh','INSTALL.md','START-HERE.txt','NOTICE.md','PRIVACY.md')
function Write-SimplyArchive([string]$Folder,[string]$Name,[string[]]$Files) {
    Write-SimplyChecksums $Folder $Files
    $stream=[IO.File]::Open((Join-Path $out $Name),[IO.FileMode]::Create)
    try{
        $zip=[IO.Compression.ZipArchive]::new($stream,[IO.Compression.ZipArchiveMode]::Create)
        try{
            foreach($file in ($Files + 'SHA256SUMS.txt')){
                [IO.Compression.ZipFileExtensions]::CreateEntryFromFile($zip,(Join-Path $Folder $file),$file) | Out-Null
            }
        }finally{$zip.Dispose()}
    }finally{$stream.Dispose()}
}
Write-SimplyArchive $stage.FullName 'Simply-TV-Portable.zip' $inner
if($IncludeViewers){
    # Never archive the controller's working directory or anything from its pairing folder.
    $controller=Get-Item -LiteralPath 'build/viewers/Simply-TV-Viewers.exe'
    if($controller.VersionInfo.ProductVersion.Split('+')[0] -ne $update.version){throw 'Viewers and the launcher must be the same version.'}
    $test=Start-Process -FilePath $controller.FullName -WindowStyle Hidden -Wait -PassThru -ArgumentList '--self-test'
    if($test.ExitCode){throw "Viewers self-test failed ($($test.ExitCode))."}
    $bundle=New-Item -ItemType Directory -Path (Join-Path $stage.FullName 'viewers')
    Copy-Item -LiteralPath $controller.FullName,'viewers/Pair-Viewers.ps1','viewers/switch.png' -Destination $bundle.FullName
    $readme=Get-Content -Raw -LiteralPath 'viewers/README.md'
    $readme=$readme.Replace('../docs/INSTALL.md',($docs+'INSTALL.md')).Replace('../PRIVACY.md','PRIVACY.md')
    $readme=$readme.Replace('../docs/images/', $images)
    Write-SimplyText (Join-Path $bundle.FullName 'README.md') $readme
    $privacy=Get-Content -Raw -LiteralPath (Join-Path $stage.FullName 'PRIVACY.md')
    $privacy=$privacy.Replace(($repo+'viewers/README.md'),'README.md')
    Write-SimplyText (Join-Path $bundle.FullName 'PRIVACY.md') $privacy
    Write-SimplyArchive $bundle.FullName 'Simply-TV-Viewers.zip' @('Simply-TV-Viewers.exe','Pair-Viewers.ps1','README.md','switch.png','PRIVACY.md')
}
Write-SimplyChecksums $out $expected
Get-Content -LiteralPath "$out/SHA256SUMS.txt"
Write-Output 'Packaged in build/release. No network publication performed.'
