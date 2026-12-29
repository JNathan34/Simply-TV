#Requires -Version 7.4
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
Set-Location $PSScriptRoot
. "$PSScriptRoot\Dependencies.ps1"
Set-SimplyAndroidTools
New-Item -ItemType Directory -Force -Path build,build/classes | Out-Null
& "$bt\aapt2.exe" compile --dir res -o build/res.zip
& "$bt\aapt2.exe" link -I $api --manifest AndroidManifest.xml -o build/raw.apk build/res.zip
$libs=foreach($dep in 'okhttp','okio','kotlin','zxing'){Get-SimplyDependency $dep}
$sources=Get-ChildItem -LiteralPath $PSScriptRoot -Filter '*.java' -File | ForEach-Object { $_.FullName }
$classesDir = Join-Path $PSScriptRoot 'build/classes'
if ((Resolve-Path -LiteralPath $classesDir).Path -ne "$PSScriptRoot\build\classes") { throw "Invalid output path" }
Get-ChildItem -LiteralPath $classesDir -Filter '*.class' -File -Recurse | Remove-Item
& "$j\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath "$api;$($libs -join ';')" -d build/classes @sources
& "$j\jar.exe" cf build/code.jar -C build/classes .
& "$j\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $api --output build build/code.jar @libs
# On Windows, some aapt2 versions put backslashes in nested asset paths.
# jar writes canonical APK paths. Only ship the runtime assets listed here.
$papers=Get-ChildItem -LiteralPath assets/wallpapers -Filter '*.jpg' -File | ForEach-Object {"assets/wallpapers/"+$_.Name}
$streaming=Get-ChildItem -LiteralPath assets/setup -Filter '*.webp' -File | Sort-Object Name | ForEach-Object {"assets/setup/"+$_.Name}
if($streaming.Count -ne 15){throw 'Expected 15 app marks for TV setup.'}
# Plezy can also be offered locally before it is installed in a second user.
$streaming+='assets/catalogue/plezy.webp'
& "$j\jar.exe" uf0 build/raw.apk assets/phone.html assets/GoogleSans.ttf assets/google-sign-in-light.png assets/google-sign-in-dark.png assets/GoogleSans-OFL.txt assets/Symbols.ttf assets/MaterialSymbols-Apache-2.0.txt assets/badges/iplayer.webp assets/badges/prime.webp assets/badges/netflix.webp assets/badges/spotify.webp assets/ZXing-Apache-2.0.txt assets/sounds/move.wav assets/sounds/select.wav assets/sounds/back.wav @streaming @papers -C build classes.dex
# D8 translates class files only. Preserve OkHttp's public suffix data and licence notice.
Push-Location build
try {
    & "$j\jar.exe" xf $libs[0] okhttp3/internal/publicsuffix/publicsuffixes.gz okhttp3/internal/publicsuffix/NOTICE
    & "$j\jar.exe" uf raw.apk okhttp3/internal/publicsuffix/publicsuffixes.gz okhttp3/internal/publicsuffix/NOTICE
} finally { Pop-Location }
$entries=& "$j\jar.exe" tf build/raw.apk
if ($papers.Count -ne 8 -or ($papers | Where-Object {$_ -notin $entries})) { throw 'Invalid wallpaper packaging.' }
if ($streaming | Where-Object {$_ -notin $entries}) { throw 'Missing setup artwork.' }
if ('okhttp3/internal/publicsuffix/publicsuffixes.gz' -notin $entries) {throw 'Missing OkHttp resource.'}
& "$bt\zipalign.exe" -f 4 build/raw.apk build/aligned.apk
Protect-SimplyPackage build/aligned.apk build/Simply-TV.apk
Write-Output "Built and verified build/Simply-TV.apk"
