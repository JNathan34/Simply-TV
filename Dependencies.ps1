# PowerShell 7.4+. Cache hits and fresh downloads are both checked.
function Get-SimplyDependency([string]$Name) {
    $pins=@{
        okhttp       = 'com.squareup.okhttp3:okhttp:4.12.0:B1050081B14BB7A3A7E55A4D3EF01B5DCFABC453B4573A4FC019767191D5F4E0'
        okio         = 'com.squareup.okio:okio-jvm:3.6.0:67543F0736FC422AE927ED0E504B98BC5E269FDA0D3500579337CB713DA28412'
        kotlin       = 'org.jetbrains.kotlin:kotlin-stdlib:2.2.10:9C67CC79EFD6B9215B49D2A4308F5F3433537376C7C88E89BDD6729BD096E61A'
        zxing        = 'com.google.zxing:core:3.5.3:8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82'
        json         = 'org.json:json:20250517:3EA61B2A06E31EDF1C91134FE9106B0EBB16628BE169F3DB75BC7A2B06B45796'
    }
    if (!$pins.ContainsKey($Name)) {throw 'Unknown dependency.'}
    $group,$artifact,$version,$expected=$pins[$Name].Split(':')
    $file="$artifact-$version.jar"
    $gradle="$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\$group\$artifact\$version"
    $dir=Join-Path $PSScriptRoot 'build\deps'
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
    $path=Join-Path $dir $file
    if (!(Test-Path -LiteralPath $path)) {
        $cached=Get-ChildItem -Path "$gradle\*\$file" -File -ErrorAction SilentlyContinue | Select-Object -First 1
        if ($cached -and (Get-FileHash -LiteralPath $cached.FullName).Hash -eq $expected) {
            Copy-Item -LiteralPath $cached.FullName -Destination $path
        } else {
            $url="https://repo.maven.apache.org/maven2/$($group.Replace('.','/'))/$artifact/$version/$file"
            Invoke-WebRequest -Uri $url -OutFile $path -MaximumRetryCount 2 -TimeoutSec 120
        }
    }
    if ((Get-FileHash -LiteralPath $path).Hash -ne $expected) {throw "Unexpected SHA-256 for $file. Check the dependency before rebuilding."}
    return $path
}

function Set-SimplyAndroidTools {
    $script:sdk = if ($env:ANDROID_HOME) {$env:ANDROID_HOME} else {"$env:LOCALAPPDATA\Android\Sdk"}
    $script:bt = "$script:sdk\build-tools\36.0.0"
    $script:api = "$script:sdk\platforms\android-36\android.jar"
    $script:j = "C:\Program Files\Android\Android Studio\jbr\bin"
    if (!(Test-Path "$script:j\javac.exe") -and $env:JAVA_HOME) {$script:j = "$env:JAVA_HOME\bin"}
    foreach ($file in "$script:bt\aapt2.exe",$script:api,"$script:j\javac.exe") {
        if (!(Test-Path -LiteralPath $file)) {throw "Missing $file. See docs/BUILD.md for the required SDK and Java tools."}
    }
}

function Protect-SimplyPackage([string]$InputApk,[string]$OutputApk) {
    # The original local key path and package IDs allow updates without losing profiles.
    $signing=Join-Path $env:LOCALAPPDATA 'PlexPointHome\Signing'
    New-Item -ItemType Directory -Force -Path $signing | Out-Null
    $store=Join-Path $signing 'home.p12'
    $password=Join-Path $signing 'password.dpapi'
    try {
        if (!(Test-Path -LiteralPath $store)) {
            if (Test-Path -LiteralPath $password) {throw "Missing signing key, restore your key before building."}
            $env:HOME_SIGNING_PASS = [Convert]::ToBase64String([Security.Cryptography.RandomNumberGenerator]::GetBytes(32))
            ConvertTo-SecureString $env:HOME_SIGNING_PASS -AsPlainText -Force | ConvertFrom-SecureString | Set-Content -LiteralPath $password
            & "$j\keytool.exe" -genkeypair -alias home -keystore $store -storepass:env HOME_SIGNING_PASS -keypass:env HOME_SIGNING_PASS -keyalg RSA -keysize 3072 -validity 10000 -dname 'CN=Simply TV'
        } else {
            $env:HOME_SIGNING_PASS = ConvertTo-SecureString (Get-Content -LiteralPath $password) | ConvertFrom-SecureString -AsPlainText
        }
        & "$j\java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt\lib\apksigner.jar" sign --ks $store --ks-pass env:HOME_SIGNING_PASS --out $OutputApk $InputApk
        & "$j\java.exe" --enable-native-access=ALL-UNNAMED -jar "$bt\lib\apksigner.jar" verify $OutputApk
    } finally { Remove-Item Env:HOME_SIGNING_PASS -ErrorAction SilentlyContinue }
}
