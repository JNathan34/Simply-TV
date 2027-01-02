# Use the matching launcher stage for the shared view, fonts, and LG SDK.
[CmdletBinding()]
param([Parameter(Mandatory)][string]$Stage,[string]$Tools="$env:LOCALAPPDATA\SimplyTV\webos-tools")
$ErrorActionPreference='Stop'
$out=Join-Path (Split-Path $PSScriptRoot) 'build\webos'
$panel=Join-Path $out ('panel-'+[guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $panel | Out-Null
foreach ($file in 'index.html','panel.js','appinfo.json') {
    Copy-Item -LiteralPath "$PSScriptRoot\panel\$file" -Destination $panel
}
foreach ($file in 'webOSTV.js','fire.js','quick.js','quick.css','setup.js','style.css','screens.css','store.js','store.css','icon.png','GoogleSans.ttf','GoogleSans-OFL.txt','Symbols.ttf','MaterialSymbols-Apache-2.0.txt','setup','NOTICE.md') {
    Copy-Item -LiteralPath "$Stage\$file" -Destination $panel -Recurse
}
if(Test-Path "$Stage\TV-UI.ttf"){ Copy-Item -LiteralPath "$Stage\TV-UI.ttf" -Destination $panel }
& "$Tools\node_modules\.bin\ares-package.cmd" $panel -o $out
if($LASTEXITCODE){throw 'Panel packaging failed'}
Write-Output "Panel directory: $panel"
