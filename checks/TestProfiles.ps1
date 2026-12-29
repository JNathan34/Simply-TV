#Requires -Version 7.4
# Off-screen instrumentation. Only the disposable, permission-free package is installed.
param([Parameter(Mandatory)][string]$Device, [switch]$Screenshots)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$root=Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $root
. "$root\Dependencies.ps1"
Set-SimplyAndroidTools
$adb="$sdk\platform-tools\adb.exe"
$id='tv.simply.profilecheck'
$key="$env:USERPROFILE\.android\debug.keystore"
$out=Join-Path $root 'build\profile-checks'
New-Item -ItemType Directory -Force -Path $out,"$out\src","$out\classes" | Out-Null
if((Resolve-Path -LiteralPath "$out\classes").Path -ne "$root\build\profile-checks\classes"){throw 'Unexpected output path'}
Get-ChildItem -LiteralPath "$out\classes" -File -Filter *.class -Recurse | Remove-Item
$libs=foreach($dep in 'okhttp','okio','kotlin','zxing'){Get-SimplyDependency $dep}
$sources=foreach($source in Get-ChildItem -LiteralPath $root -File -Filter '*.java'){
    if($source.Name -notin 'Library.java','GoogleLogin.java','YouTubeFeed.java','LayoutSync.java'){$source.FullName;continue}
    $code=Get-Content -Raw -LiteralPath $source.FullName
    $code=$code.Replace('OkHttpClient.Builder()','OkHttpClient.Builder().addInterceptor(ProfileCheck::respond)')
    if(!$code.Contains('ProfileCheck::respond')){throw "Missing fixture for $source"}
    $dest=Join-Path "$out\src" $source.Name
    Set-Content -LiteralPath $dest -Value $code -Encoding utf8
    $dest
}
$sources+="$PSScriptRoot\ProfileCheck.java"
$manifest=(Get-Content -LiteralPath "$PSScriptRoot\preview\AndroidManifest.xml" -Raw).Replace('tv.simply.showcase',$id)
$manifest=$manifest.Replace('<application ','<application android:debuggable="true" ').Replace('android:exported="true"','android:exported="false"')
$manifest=$manifest.Replace('</manifest>','<instrumentation android:name="uk.plexpoint.tvhome.ProfileCheck" android:targetPackage="tv.simply.profilecheck"/></manifest>')
Set-Content -LiteralPath "$out\AndroidManifest.xml" -Value $manifest -Encoding utf8
& "$bt\aapt2.exe" compile --dir res -o "$out\res.zip"
& "$bt\aapt2.exe" link -I $api --manifest "$out\AndroidManifest.xml" --version-code 1 --version-name 2.26.0 -o "$out\raw.apk" "$out\res.zip"
& "$j\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath "$api;$($libs -join ';')" -d "$out\classes" @sources
& "$j\jar.exe" cf "$out\code.jar" -C "$out\classes" .
& "$j\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $api --output $out "$out\code.jar" @libs
& "$j\jar.exe" uf0 "$out\raw.apk" assets/GoogleSans.ttf assets/Symbols.ttf assets/google-sign-in-light.png assets/google-sign-in-dark.png assets/wallpapers assets/setup assets/badges -C $out classes.dex
& "$bt\zipalign.exe" -f 4 "$out\raw.apk" "$out\aligned.apk"
& "$j\java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt\lib\apksigner.jar" sign --ks $key --ks-key-alias androiddebugkey --ks-pass pass:android --out "$out\test.apk" "$out\aligned.apk"
$info=& "$bt\aapt2.exe" dump badging "$out\test.apk"
if($info -match '^uses-permission' -or !($info -match "^package: name='$([regex]::Escape($id))'")){throw 'Unexpected test manifest'}
if((& $adb -s $Device shell am get-current-user).Trim() -ne '0'){throw 'Run this check in the main Android user.'}
if((& $adb -s $Device shell pm list packages -u --user 0 $id) -contains "package:$id"){throw 'Test package already present. Refusing to replace it.'}
if(!((& $adb -s $Device shell dumpsys power) -match 'mWakefulness=Awake')){throw 'Test device is asleep'}
$install=& $adb -s $Device install --user 0 "$out\test.apk"
if($install -notcontains 'Success'){throw "Fixture install failed. $install"}
try{
    $result=& $adb -s $Device shell am instrument --user 0 -w "$id/uk.plexpoint.tvhome.ProfileCheck"
    $result
    if(!($result -match 'INSTRUMENTATION_CODE: -1')){throw 'Profile checks failed'}
    if($Screenshots){
        foreach($name in 'adding','picker','link','ready','commands','commands-focus','services','hidden','player','apps','empty','wallpaper','library','opening','simple','viewer-add','viewer-change','viewer-welcome','saver-light','saver-gallery'){
            & $adb -s $Device exec-out run-as $id cat "files/$name.png" > "$out\$name.png"
        }
    }
}finally{
    & $adb -s $Device uninstall $id
}
