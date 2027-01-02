param([string]$Tools = "$env:LOCALAPPDATA\SimplyTV\webos-tools")
$ErrorActionPreference = 'Stop'
$root = Split-Path $PSScriptRoot
$out = Join-Path $root 'build\webos'
$stage = Join-Path $out ('stage-' + [guid]::NewGuid().ToString('N'))
$cli = Join-Path $Tools 'node_modules\@webos-tools\cli'
$package = Join-Path $Tools 'node_modules\.bin\ares-package.cmd'
if (!(Test-Path $package)) { throw 'Install @webos-tools/cli as described in webos/README.md first.' }
$sdk = Get-ChildItem "$cli\files\templates\tv-sdk-templates\bootplate-web" -Recurse -Filter webOSTV.js | Select-Object -First 1
if (!$sdk) { throw 'The LG CLI web application template is missing.' }
New-Item -ItemType Directory -Path $stage -Force | Out-Null
foreach ($file in 'index.html','appinfo.json','intro.js','style.css','app.js','library.js','google.js','layout.js','setup.js','settings.js','screens.css','search.css','search.js','ambient.js','ambient.css','weather.js','weather.css','lock.js','lock.css','remote.js','remote.css','store.js','store.css','quick.js','quick.css') {
    Copy-Item "$PSScriptRoot\$file" $stage
}
Copy-Item $sdk.FullName $stage
Copy-Item "$PSScriptRoot\launch.png","$PSScriptRoot\spark.png" $stage
Copy-Item "$root\NOTICE.md" $stage
$inventory = Join-Path $out 'inventory\apps.json'
$apps = if (Test-Path -LiteralPath $inventory) { Get-Content -Raw -LiteralPath $inventory | ConvertFrom-Json | Select-Object -Property id,name,icon,color }
$hd = Join-Path $out 'inventory\hd'
if ($apps -and (Test-Path -LiteralPath "$hd\sources.json")) {
    $destination = New-Item -ItemType Directory -Path "$stage\hd" -Force
    $sources = Get-Content -Raw -LiteralPath "$hd\sources.json" | ConvertFrom-Json
    $credits = @()
    foreach ($item in $sources) {
        $app = $apps | Where-Object id -CEQ $item.id | Select-Object -First 1
        if (!$app -or $item.name -cnotmatch '^[a-z0-9_.-]+\.(png|webp|svg)$' -or
            [IO.Path]::GetFileNameWithoutExtension($item.name) -cne $app.id) { continue }
        $source = Join-Path $hd $item.name
        if (!(Test-Path -LiteralPath $source)) { continue }
        if ((Get-FileHash -LiteralPath $source -Algorithm SHA256).Hash -ne $item.sha256) {
            throw "Unexpected artwork checksum for $($app.name)"
        }
        Copy-Item -LiteralPath $source -Destination $destination.FullName
        $app | Add-Member -NotePropertyName artwork -NotePropertyValue $item.name
        $credits += "- $($app.name) — $($item.origin)"
    }
    Add-Content -LiteralPath "$stage\NOTICE.md" -Encoding utf8 -Value (@('','## App artwork','') + $credits)
}
$inventoryData = ConvertTo-Json -InputObject @($apps | Where-Object { $_ }) -Compress
"window.tvInventory = $inventoryData;" | Set-Content (Join-Path $stage 'inventory.js') -Encoding utf8
if (Test-Path (Join-Path $out 'inventory\icons')) { Copy-Item (Join-Path $out 'inventory\icons') $stage -Recurse }
node "$PSScriptRoot\fire-source.cjs" $stage
if ($LASTEXITCODE) { throw 'Check the Fire TV source bindings.' }
Copy-Item "$root\res\drawable-nodpi\icon.png","$root\assets\GoogleSans.ttf","$root\assets\GoogleSans-OFL.txt" $stage
# The TV reads fonts from its own storage. Keep the full face for other
# scripts and use a small, uncompressed subset for the local navigation.
$python = Get-Command python -CommandType Application -ErrorAction SilentlyContinue | Select-Object -First 1
if ($python -and ($python.Source -notlike '*\WindowsApps\python.exe' -or
    (Test-Path "$env:LOCALAPPDATA\Microsoft\WindowsApps\PythonSoftwareFoundation.Python.*\python.exe"))) {
    $ranges='U+0000-024F,U+0300-036F,U+1E00-1EFF,U+2000-206F,U+20A0-20CF,U+2100-214F,U+2190-21FF,U+2200-22FF,U+2500-26FF,U+2700-27BF,U+FEFF,U+FFFD'
    & $python.Source -m fontTools.subset "$stage\GoogleSans.ttf" "--output-file=$stage\TV-UI.ttf" "--unicodes=$ranges" '--layout-features=*' --no-recalc-timestamp 2>$null
    if ($LASTEXITCODE -eq 0) {
        Add-Content "$stage\style.css" -Encoding utf8 -Value "@font-face{font-family:TV;src:url(TV-UI.ttf);font-weight:100 1000;unicode-range:$ranges}"
    } else { Write-Warning 'Install fonttools for the smaller UI font. Using the complete Google Sans face.' }
}
Copy-Item "$root\assets\setup" $stage -Recurse
Copy-Item "$PSScriptRoot\catalogue\*.jpg" "$stage\setup"
Get-Content "$PSScriptRoot\catalogue\credits.md" | Add-Content "$stage\NOTICE.md" -Encoding utf8
# webOS renders this app at 1920 wide. Keep the full aspect ratio so both
# the centred screensaver and the higher Home crop retain their framing.
Add-Type -AssemblyName PresentationCore
$papers = New-Item -ItemType Directory -Path "$stage\wallpapers"
foreach ($file in Get-ChildItem -LiteralPath "$root\assets\wallpapers" -File -Filter '*.jpg') {
    $image = [System.Windows.Media.Imaging.BitmapImage]::new()
    $image.BeginInit()
    $image.CacheOption = 'OnLoad'
    $image.UriSource = [uri]$file.FullName
    $image.DecodePixelWidth = 1920
    $image.EndInit()
    if ($image.PixelHeight -lt 1080) { throw "Wallpaper too short for Home $file" }
    $jpg = [System.Windows.Media.Imaging.JpegBitmapEncoder]::new()
    $jpg.QualityLevel = 95
    $jpg.Frames.Add([System.Windows.Media.Imaging.BitmapFrame]::Create($image))
    $stream = [IO.File]::Create((Join-Path $papers.FullName $file.Name))
    try { $jpg.Save($stream) } finally { $stream.Dispose() }
}
Copy-Item "$root\assets\badges","$root\assets\sounds" $stage -Recurse
Copy-Item "$root\docs\brand\mark.svg","$root\assets\google-sign-in-*.png","$root\assets\Symbols.ttf","$root\assets\MaterialSymbols-Apache-2.0.txt" $stage
Copy-Item "$env:LOCALAPPDATA\SimplyTV\qr\node_modules\qrcode-generator\dist\qrcode.js" $stage
$service = Join-Path $out ('svc-' + [guid]::NewGuid().ToString('N'))
Copy-Item "$PSScriptRoot\google-service" $service -Recurse
node "$PSScriptRoot\google-roots.cjs" $service
if ($LASTEXITCODE) { throw 'Cannot build service TLS trust bundle.' }
& $package $stage $service -o $out
if ($LASTEXITCODE) { throw 'LG packaging failed.' }
Write-Output "Preview directory: $stage"
