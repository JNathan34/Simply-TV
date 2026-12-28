#Requires -Version 7.4
param([switch]$SurfaceTest)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$root=Split-Path -Parent (Split-Path -Parent $PSScriptRoot)
Set-Location -LiteralPath $root
. "$root\Dependencies.ps1"
Set-SimplyAndroidTools
$debugKey="$env:USERPROFILE\.android\debug.keystore"
if(!(Test-Path -LiteralPath $debugKey)){ throw 'Create a standard Android Studio debug keystore before building the preview.' }
$out=Join-Path $root 'build\preview'
New-Item -ItemType Directory -Path $out,"$out\classes","$out\src" -Force | Out-Null
if((Resolve-Path -LiteralPath "$out\classes").Path -ne "$root\build\preview\classes"){throw 'Unexpected output path.'}
Get-ChildItem -LiteralPath "$out\classes" -File -Filter *.class -Recurse | Remove-Item
$libs=foreach($dep in 'okhttp','okio','kotlin','zxing'){Get-SimplyDependency $dep}
$sources=foreach($source in Get-ChildItem -LiteralPath $root -Filter '*.java' -File){
    $text=Get-Content -LiteralPath $source.FullName -Raw
    switch($source.Name){
        'Home.java' {
            $text=$text.Replace('checkPair(getIntent());lib.restore();tube.restore();','Showcase.load(this);')
            $text=$text.Replace('fav.clear();','all.keySet().retainAll(Arrays.asList(INITIAL.split(",")));fav.clear();')
            $text=$text.Replace('if(lib.linked()&&(lastSync','if(false&&(lastSync')
            $text=$text.Replace('if(!overlay()&&lastMinute!=minute)','if(false)')
            $text=$text.Replace('if(showSpotlight&&rotate&&page', 'if(false&&showSpotlight&&rotate&&page')
            $text=$text.Replace('notifyReady=true','notifyReady=false')
            $text=$text.Replace('super.onNewIntent(i);checkPair(i);','super.onNewIntent(i);')
            $text=$text.Replace('Showcase.load(this);','Showcase.load(this);if(getIntent().getBooleanExtra("show_prompt",false))panels.open(Panels.PROMPT);')
            if(!$text.Contains('Showcase.load(this);')){throw 'Missing preview data entry point.'}
        }
        'Artwork.java' {$text=$text.Replace('private Bitmap stage(', 'Bitmap stage(').Replace('int budget=small?24:36;', 'int budget=48;')}
        'Panels.java' {
            # Use synthetic device states in screen captures. No network or Bluetooth access.
            $text=$text.Replace('String link=tv.connection();','String link="Wi-Fi connected";')
            $text=$text.Replace('devices.nearby.networkStatus(link)','"Connected"').Replace('devices.nearby.bluetoothStatus()','"Connected"')
            $text=$text.Replace('android.provider.Settings.Global.getInt(h.getContentResolver(),android.provider.Settings.Global.ADB_ENABLED,0)==1','true')
        }
        'Wallpapers.java' {
            if($SurfaceTest){$text=$text.Replace('return mode.getPhysicalWidth()>=3840&&mode.getPhysicalHeight()>=2160;', 'return true;')}
        }
    }
    $dest=Join-Path "$out\src" $source.Name
    Set-Content -LiteralPath $dest -Value $text -Encoding utf8
    $dest
}
$sources+="$PSScriptRoot\Showcase.java"
& "$bt\aapt2.exe" link -I $api --manifest "$PSScriptRoot\AndroidManifest.xml" -o "$out\raw.apk"
& "$j\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath "$api;$($libs -join ';')" -d "$out\classes" @sources
& "$j\jar.exe" cf "$out\code.jar" -C "$out\classes" .
& "$j\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $api --output $out "$out\code.jar" @libs
New-Item -ItemType Directory -Force -Path "$out\assets\sample" | Out-Null
Copy-Item -LiteralPath "$PSScriptRoot\sample\featured.png","$PSScriptRoot\sample\programmes.png" -Destination "$out\assets\sample"
& "$j\jar.exe" uf0 "$out\raw.apk" assets/GoogleSans.ttf assets/GoogleSans-OFL.txt assets/Symbols.ttf assets/MaterialSymbols-Apache-2.0.txt assets/badges/iplayer.webp assets/badges/prime.webp assets/badges/netflix.webp assets/badges/spotify.webp assets/ZXing-Apache-2.0.txt assets/wallpapers -C $out classes.dex -C $out assets/sample/featured.png -C $out assets/sample/programmes.png
& "$bt\zipalign.exe" -f 4 "$out\raw.apk" "$out\aligned.apk"
& "$j\java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt\lib\apksigner.jar" sign --ks $debugKey --ks-key-alias androiddebugkey --ks-pass pass:android --out "$out\sample.apk" "$out\aligned.apk"
& "$j\java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt\lib\apksigner.jar" verify "$out\sample.apk"
$package=& "$bt\aapt2.exe" dump badging "$out\sample.apk"
if($package -match '^uses-permission' -or !($package -match "^package: name='tv.simply.showcase'")){throw 'Unexpected preview manifest.'}
'Offline sample is in build/preview/sample.apk'
