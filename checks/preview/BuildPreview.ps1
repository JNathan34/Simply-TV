#Requires -Version 7.4
param([switch]$SurfaceTest,[switch]$DemoApps)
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
            $text=$text.Replace('checkPair(getIntent());readViewerIntent(getIntent());','')
            $text=$text.Replace('lib.restore();tube.restore();','Showcase.load(this);')
            $text=$text.Replace('welcome=new Welcome(this);','pref.edit().putBoolean("welcome.pending",getIntent().getBooleanExtra("show_setup",false)).apply(); welcome=new Welcome(this);')
            $text=$text.Replace('boolean changed=!all.equals(previous);','all.keySet().retainAll(Arrays.asList(INITIAL.split(",")));boolean changed=!all.equals(previous);')
            if($DemoApps){
                $text=$text.Replace('App(ResolveInfo info){','App(String key,String label,Drawable tile){pkg=real=key;name=label;icon=tile;tvEntry=true;} App(ResolveInfo info){')
                $text=$text.Replace('all.keySet().retainAll(Arrays.asList(INITIAL.split(",")));','Showcase.apps(this);')
            }
            $text=$text.Replace('if(!simple&&lib.linked()&&(lastSync','if(false&&(lastSync')
            # Offline sample bitmaps only exist in this Activity's cache.
            # No web source exists to re-fetch them after a brief pause.
            $text=$text.Replace('art.lowMemory();wallpapers.trim();','wallpapers.trim();')
            $text=$text.Replace('if(!overlay()&&lastMinute!=minute)','if(false)')
            $text=$text.Replace('if(showSpotlight&&rotate&&page', 'if(false&&showSpotlight&&rotate&&page')
            $text=$text.Replace('notifyReady=true','notifyReady=false')
            $text=$text.Replace('+" queryRevision="','+" entryTest="+panels.devices.eyeFocused+"/"+panels.devices.revealPassword+"/"+panels.devices.input.query.isEmpty()+" queryRevision="')
            $text=$text.Replace('screen.skipIntro();checkPair(i);','screen.skipIntro();')
            $text=$text.Replace('private void launchNow(String pkg){','private void launchNow(String pkg){if(screen!=null){toast("Offline preview");return;}')
            $text=$text.Replace('boolean open(Intent intent){','boolean open(Intent intent){if(screen!=null){toast("Offline preview");return false;}')
            $text=$text.Replace('Showcase.load(this);','if(!getIntent().getBooleanExtra("show_setup",false))Showcase.load(this);if(getIntent().getBooleanExtra("show_prompt",false))panels.open(Panels.PROMPT);')
            if(!$text.Contains('Showcase.load(this);')){throw 'Missing preview data entry point.'}
            if(!$text.Contains('if(screen!=null){toast("Offline preview");return;}')){throw 'Missing app launch guard.'}
        }
        'Welcome.java' {
            $text=$text.Replace('&&h.accounts.ids().isEmpty())open(false);',')open(false);')
        }
        'SetupStore.java' {
            if($DemoApps){
                $text=$text.Replace('void draw(Screen s,String pkg,','boolean ready(String pkg){return marks.containsKey(pkg);} void draw(Screen s,String pkg,')
            }
            # Render the Fire TV picker without ever opening a real store.
            $text=$text.Replace('boolean play=enabled(StoreData.PLAY);','boolean play=false;')
            $text=$text.Replace('amazon=enabled(StoreData.AMAZON)&&(h.panels.devices.accessPanel.fire||!play);','amazon=true;')
            if(!$text.Contains('Intent target=listing(pkg,search);')){throw 'Missing preview store guard.'}
            $text=$text.Replace('Intent target=listing(pkg,search);','if(h!=null)return false; Intent target=listing(pkg,search);')
        }
        'Screen.java' {
            if($DemoApps){
                $text=$text.Replace('void appImage(String pkg,float x,float y,float w,float ht,float radius){',
                    'void appImage(String pkg,float x,float y,float w,float ht,float radius){
                        if(Showcase.banners!=null&&Showcase.banners.ready(pkg)){
                            Showcase.banners.draw(this,pkg,x,y,w,ht,radius);return;
                        }')
                if(!$text.Contains('Showcase.banners.draw')){throw 'Missing preview banner renderer.'}
            }
        }
        'YouTubeFeed.java' {
            $text=$text.Replace('return visible()&&h.accounts.linked()&&h.pref.contains(key("grant"));','return visible()&&h.accounts.linked()&&!subscriptions.isEmpty();')
        }
        'Artwork.java' {$text=$text.Replace('private Bitmap stage(', 'Bitmap stage(').Replace('int budget=small?24:36;', 'int budget=48;')}
        'Panels.java' {
            # Use synthetic device states in screen captures. No network or Bluetooth access.
            $text=$text.Replace('String link=tv.connection();','String link="Wi-Fi connected";')
            $text=$text.Replace('devices.nearby.networkStatus(link)','"Connected"').Replace('devices.nearby.bluetoothStatus()','"Connected"')
            $text=$text.Replace('android.provider.Settings.Global.getInt(h.getContentResolver(),android.provider.Settings.Global.ADB_ENABLED,0)==1','true')
        }
        'QuickSettings.java' {
            $text=$text.Replace('String link=p.tv.connection();','String link=h.getIntent().getBooleanExtra("sample_ethernet",false)?"Ethernet connected":"Wi-Fi connected";')
            $text=$text.Replace('p.devices.nearby.networkStatus(link)','"Connected"').Replace('p.devices.nearby.bluetoothStatus()','"Connected"')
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
$release=([xml](Get-Content -LiteralPath "$root\AndroidManifest.xml" -Raw)).manifest
$android='http://schemas.android.com/apk/res/android'
$code=$release.GetAttribute('versionCode',$android)
$name=$release.GetAttribute('versionName',$android)
if($code -notmatch '^[1-9][0-9]*$' -or $name -notmatch '^[0-9]+\.[0-9]+\.[0-9]+$'){throw 'Missing release version.'}
& "$bt\aapt2.exe" compile --dir res -o "$out\res.zip"
& "$bt\aapt2.exe" link -I $api --manifest "$PSScriptRoot\AndroidManifest.xml" --version-code $code --version-name $name -o "$out\raw.apk" "$out\res.zip"
if($DemoApps){
    $fixture=Get-Content -LiteralPath "$PSScriptRoot\Showcase.java" -Raw
    $fixture=$fixture.Replace('static void load(Home h){','static SetupStore banners;
    static void apps(Home h){
        h.all.clear();
        for(String id:Home.INITIAL.split(",")){
            if(StoreData.AMAZON.equals(id)){h.all.put(id,h.new App(id,"Appstore",null));continue;}
            if(Home.LIVE.equals(id)){h.all.put(id,h.new App(id,"Live TV",null));continue;}
            for(StoreData.Entry a:StoreData.APPS)if(a.service.equals(id)){
                try(InputStream in=h.getAssets().open("catalogue/"+a.mark+".webp")){
                    h.all.put(id,h.new App(id,a.label,new android.graphics.drawable.BitmapDrawable(h.getResources(),in)));
                }catch(Exception e){throw new IllegalStateException(e);}
            }
        }
    }
    static void load(Home h){
        banners=new SetupStore(h);banners.open();')
    $sources=$sources[0..($sources.Length-2)]
    Set-Content -LiteralPath "$out\src\Showcase.java" -Value $fixture -Encoding utf8
    $sources+="$out\src\Showcase.java"
}
& "$j\javac.exe" -encoding UTF-8 --release 8 -Xlint:-options -classpath "$api;$($libs -join ';')" -d "$out\classes" @sources
& "$j\jar.exe" cf "$out\code.jar" -C "$out\classes" .
& "$j\java.exe" -cp "$bt\lib\d8.jar" com.android.tools.r8.D8 --min-api 26 --lib $api --output $out "$out\code.jar" @libs
New-Item -ItemType Directory -Force -Path "$out\assets\sample" | Out-Null
Copy-Item -LiteralPath "$PSScriptRoot\sample\featured.png","$PSScriptRoot\sample\programmes.png" -Destination "$out\assets\sample"
& "$j\jar.exe" uf0 "$out\raw.apk" assets/phone.html assets/GoogleSans.ttf assets/google-sign-in-light.png assets/google-sign-in-dark.png assets/GoogleSans-OFL.txt assets/Symbols.ttf assets/MaterialSymbols-Apache-2.0.txt assets/badges/iplayer.webp assets/badges/prime.webp assets/badges/netflix.webp assets/badges/spotify.webp assets/ZXing-Apache-2.0.txt assets/sounds/move.wav assets/sounds/select.wav assets/sounds/back.wav assets/setup assets/catalogue/youtube.webp assets/catalogue/netflix.webp assets/catalogue/plex.webp assets/catalogue/prime.webp assets/catalogue/spotify.webp assets/catalogue/bbc.webp assets/catalogue/plezy.webp assets/wallpapers -C $out classes.dex -C $out assets/sample/featured.png -C $out assets/sample/programmes.png
& "$bt\zipalign.exe" -f 4 "$out\raw.apk" "$out\aligned.apk"
& "$j\java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt\lib\apksigner.jar" sign --ks $debugKey --ks-key-alias androiddebugkey --ks-pass pass:android --out "$out\sample.apk" "$out\aligned.apk"
& "$j\java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt\lib\apksigner.jar" verify "$out\sample.apk"
$package=& "$bt\aapt2.exe" dump badging "$out\sample.apk"
if($package -match '^uses-permission' -or !($package -match "^package: name='tv\.simply\.showcase' versionCode='$code' versionName='$([regex]::Escape($name))'")){throw 'Unexpected preview manifest.'}
'Offline sample is in build/preview/sample.apk'
