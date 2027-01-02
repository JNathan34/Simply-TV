# Optional LG Home Helper integration for Simply TV. Run on a paired Windows PC.
[CmdletBinding()]
param(
    [ValidateSet('Status','Install','Start','Stop','Settings','VisitLG')]
    [string]$Action='Status',
    [ValidatePattern('^[a-zA-Z0-9._-]+$')]
    [string]$Device='lg-oled',
    [string]$Tools="$env:LOCALAPPDATA\SimplyTV\webos-tools"
)
$ErrorActionPreference='Stop'
$bin=Join-Path $Tools 'node_modules\.bin'
$helper='io.github.theogal.homehelper'
$settings="$helper.settings"
$target='uk.plexpoint.simplytv'
$version='1.2.4'
$packages=[ordered]@{
    "io.github.theogal.homehelper.settings_1.2.4_all.ipk"='8963b77c4dd8e7ffd71be9eb7c129618c06d681301406b29710704c31402484f'
    "io.github.theogal.homehelper_1.2.4_arm.ipk"='6da943eaa62c6adfc94ccacc523ab7e8dec7697f056320f8794faaf384cbc291'
}
function Invoke-LGCommand([string]$Tool,[string[]]$Options) {
    & "$bin\ares-$Tool.cmd" -d $Device @Options
    if($LASTEXITCODE){ throw "ares-$Tool failed on $Device." }
}
# Recovery always works independently of the launcher and Settings package.
if($Action -eq 'Stop'){
    Invoke-LGCommand launch @($helper,'-p',"{'nativeHomeStop':true}")
    Write-Output 'Stop requested. Check the status before removing either package.'
    return
}
if($Action -eq 'Settings'){ Invoke-LGCommand launch @($settings); return }
if($Action -eq 'VisitLG'){ Invoke-LGCommand launch @($helper,'-p',"{'nativeHomeVisitLG':true}"); return }

$installed=@(Invoke-LGCommand install @('--list') | ForEach-Object { $_.Trim() })
if($Action -eq 'Status'){
    $state=[ordered]@{
        SimplyTV=$installed -contains $target
        HomeHelper=$installed -contains $helper
        Settings=$installed -contains $settings
        Target=$null
        Paired=$null
        Running=$null
    }
    if($state.HomeHelper -and $state.Settings){
        # Only the helper's public status and target. The TV stores its pairing key separately.
        $folder="/media/developer/apps/usr/palm/services/$settings.service/state"
        $rows=Invoke-LGCommand novacom @('-r',"cd $folder && for f in target.json helper.json; do if test -f `$f; then cat `$f; echo; fi; done; date +%s")
        $tvTime=($rows | Where-Object { $_ -match '^\d{10}$' } | Select-Object -Last 1)
        foreach ($line in $rows) {
            if($line -notmatch '^\{') {continue}
            $info=$line | ConvertFrom-Json
            if($info.id){ $state.Target=$info.id }
            if($null -ne $info.running){
                $state.Paired=$info.paired
                if(!$info.running){ $state.Running=$false }
                elseif($tvTime){
                    $age=([long]$tvTime*1000)-[long]$info.time
                    $state.Running=($age -ge -1000 -and $age -lt 60000)
                }
            }
        }
    }
    [pscustomobject]$state
    return
}
if($installed -notcontains $target){throw 'Install Simply TV before using Home Helper.'}
if($Action -eq 'Install'){
    $cache=Join-Path $env:LOCALAPPDATA "SimplyTV\home-helper\v$version"
    New-Item -ItemType Directory -Force -Path $cache | Out-Null
    # Verify both packages before modifying anything on the TV. Never overwrite an existing setup.
    if($installed -contains $helper -or $installed -contains $settings){
        throw 'Home Helper is already installed or partially installed. Check Status and Settings first.'
    }
    foreach($name in $packages.Keys){
        $file=Join-Path $cache $name
        if(!(Test-Path -LiteralPath $file)){
            Invoke-WebRequest -Uri "https://github.com/TheoGal/lg-homehelper/releases/download/v$version/$name" -OutFile $file
        }
        if((Get-FileHash -LiteralPath $file -Algorithm SHA256).Hash -ne $packages[$name]){throw "Unexpected SHA256 for $name."}
    }
    foreach($name in $packages.Keys){ Invoke-LGCommand install @((Join-Path $cache $name)) }
    Write-Output 'Both packages installed. Start separately when ready to press Allow on the TV.'
    return
}
if($installed -notcontains $helper -or $installed -notcontains $settings){throw 'Both Home Helper packages are required.'}
# One request sets the choice before the helper checks for an existing pairing.
Invoke-LGCommand launch @($helper,'-p',"{'nativeHomeTarget':'$target','nativeHomeStart':true}")
Write-Output 'Start requested. Press Allow if prompted. Check Status, then test Home from another app.'
