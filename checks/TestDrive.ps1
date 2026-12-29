$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$root=Split-Path -Parent $PSScriptRoot
. "$root\Dependencies.ps1"
Set-SimplyAndroidTools
$out=Join-Path $root 'build\drive-checks'
New-Item -ItemType Directory -Path $out -Force | Out-Null
$jars=foreach($dep in 'json','okhttp','okio','kotlin','zxing'){Get-SimplyDependency $dep}
$cp="$out;$($jars -join ';');$api"
$javaFiles=(Get-ChildItem -LiteralPath $root -Filter '*.java' -File).FullName
& "$j\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath $cp -d $out @javaFiles "$PSScriptRoot\DriveLayoutCheck.java" "$PSScriptRoot\DashboardCheck.java" "$PSScriptRoot\LibraryDriveFixture.java" "$PSScriptRoot\LibrarySyncCheck.java"
& "$j\java.exe" -cp $cp uk.plexpoint.tvhome.DriveLayoutCheck
& "$j\java.exe" -cp $cp uk.plexpoint.tvhome.LibrarySyncCheck
& "$j\java.exe" -cp $cp uk.plexpoint.tvhome.DashboardCheck
& node --test "$PSScriptRoot\signin.test.mjs"
