$ErrorActionPreference = 'Stop'
$PSNativeCommandUseErrorActionPreference = $true
$root = Split-Path -Parent $PSScriptRoot
. "$root\Dependencies.ps1"
Set-SimplyAndroidTools
$java=$j
$output = Join-Path $root 'build\checks'
New-Item -ItemType Directory -Path $output -Force | Out-Null
& "$java\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -d $output "$root\SearchText.java" "$PSScriptRoot\SearchTextCheck.java" "$root\PhoneLink.java" "$PSScriptRoot\PhoneLinkCheck.java"
& "$java\java.exe" -cp $output uk.plexpoint.tvhome.SearchTextCheck
& "$java\java.exe" -cp $output uk.plexpoint.tvhome.PhoneLinkCheck "$root\assets\phone.html"
