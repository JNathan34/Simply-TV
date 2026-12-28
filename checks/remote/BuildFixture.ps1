#Requires -Version 7.4
# Standalone second app for checking overlaid quick settings. Never included in a release.
Set-Location -LiteralPath (Split-Path -Parent (Split-Path -Parent $PSScriptRoot))
if (!(Test-Path -LiteralPath "$env:USERPROFILE/.android/debug.keystore")) {
    throw 'The fixture needs an Android Studio debug keystore. Never use the release key.'
}
$ErrorActionPreference="Stop"
$PSNativeCommandUseErrorActionPreference=$true
. "./Dependencies.ps1"
Set-SimplyAndroidTools
$tmp='build/remote-check'
New-Item -ItemType Directory -Path "$tmp/classes" -Force | Out-Null
& "$j/javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath $api -d "$tmp/classes" "checks/remote/RemoteFixture.java"
& "$j/jar.exe" cf "$tmp/code.jar" -C "$tmp/classes" .
& "$j/java.exe" -cp "$bt/lib/d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $api --output "$tmp" "$tmp/code.jar"
foreach($n in 1,2){
@"
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="tv.simply.remotetest" android:versionCode="$n" android:versionName="$n.0">
  <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="35"/>
  <application android:label="Remote check" android:allowBackup="false" android:theme="@android:style/Theme.Material.NoActionBar.Fullscreen">
   <activity android:name=".RemoteFixture" android:exported="true" android:screenOrientation="landscape">
    <intent-filter><action android:name="android.intent.action.MAIN"/><category android:name="android.intent.category.LEANBACK_LAUNCHER"/></intent-filter>
   </activity>
  </application>
</manifest>
"@ | Set-Content "$tmp/AndroidManifest.xml" -Encoding utf8
& "$bt/aapt2.exe" link -I $api --manifest "$tmp/AndroidManifest.xml" -o "$tmp/raw.apk"
& "$j/jar.exe" uf "$tmp/raw.apk" -C "$tmp" classes.dex
& "$bt/zipalign.exe" -f 4 "$tmp/raw.apk" "$tmp/aligned.apk"
& "$j/java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt/lib/apksigner.jar" sign --ks "$env:USERPROFILE/.android/debug.keystore" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$tmp/test$n.apk" "$tmp/aligned.apk"
& "$j/java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt/lib/apksigner.jar" verify "$tmp/test$n.apk"
}
Write-Output 'Built and verified build/remote-check/test1.apk and test2.apk.'
