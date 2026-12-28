#Requires -Version 7.4
$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
Set-Location $PSScriptRoot
. "$PSScriptRoot\Dependencies.ps1"
Set-SimplyAndroidTools
$classesDir = Join-Path $PSScriptRoot 'build/key/release-classes'
New-Item -ItemType Directory -Force -Path $classesDir | Out-Null
if ((Resolve-Path -LiteralPath $classesDir).Path -ne "$PSScriptRoot\build\key\release-classes") { throw 'Invalid output path' }
Get-ChildItem -LiteralPath $classesDir -Filter '*.class' -File -Recurse | Remove-Item
& "$bt\aapt2.exe" compile --dir helper/res -o build/key/res.zip
& "$bt\aapt2.exe" link -I $api --manifest helper/AndroidManifest.xml -o build/key/raw.apk build/key/res.zip
& "$j\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath $api -d build/key/release-classes helper/HomeRedirect.java SimplyIntro.java
& "$j\jar.exe" cf build/key/code.jar -C build/key/release-classes .
& "$j\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $api --output build/key build/key/code.jar
& "$j\jar.exe" uf build/key/raw.apk -C build/key classes.dex
& "$bt\zipalign.exe" -f 4 build/key/raw.apk build/key/aligned.apk
Protect-SimplyPackage build/key/aligned.apk build/key/Simply-TV-Home-Button.apk
Write-Output "Built and verified build/key/Simply-TV-Home-Button.apk"
