$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$root = Split-Path -Parent $PSScriptRoot
. "$root\Dependencies.ps1"
Set-SimplyAndroidTools
$java=$j
$output = Join-Path $root 'build\checks'
New-Item -ItemType Directory -Path $output -Force | Out-Null
$jar=Get-SimplyDependency json
$cp="$output;$jar;$api"
& "$java\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath $cp -d $output "$root\Title.java" "$root\SearchText.java" "$root\TvKeys.java" "$root\YouTubeData.java" "$root\YouTubeSnapshot.java" "$root\ChannelDirectory.java" "$PSScriptRoot\HomeCheck.java" "$root\Navigation.java" "$root\SessionPolicy.java" "$root\PlexLink.java" "$root\StoreData.java" "$root\SearchRows.java" "$root\FilmInfo.java" "$PSScriptRoot\LayoutCheck.java" "$root\UpdateMeta.java" "$root\WatchSources.java" "$root\HomePicks.java" "$root\ServiceData.java" "$PSScriptRoot\ReleaseCheck.java"
& "$java\java.exe" -cp $cp uk.plexpoint.tvhome.HomeCheck
& "$java\java.exe" -cp $cp uk.plexpoint.tvhome.LayoutCheck
& "$java\java.exe" -cp $cp uk.plexpoint.tvhome.ReleaseCheck
& "$java\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath $cp -d $output "$root\LayoutData.java" "$PSScriptRoot\LayoutBackupCheck.java"
& "$java\java.exe" -cp $cp uk.plexpoint.tvhome.LayoutBackupCheck
& "$java\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath $cp -d $output "$root\SetupApps.java" "$PSScriptRoot\SetupAppsCheck.java"
& "$java\java.exe" -cp $cp uk.plexpoint.tvhome.SetupAppsCheck
