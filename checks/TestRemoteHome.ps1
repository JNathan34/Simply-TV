#Requires -Version 7.4
# Run only the event parser on generated records. This test does not open
# an input device, pair a remote, emit keys or start any activity.
param([Parameter(Mandatory)][string]$Device)
$ErrorActionPreference='Stop'
$root=Split-Path -Parent $PSScriptRoot
. "$root\Dependencies.ps1"
Set-SimplyAndroidTools
$adb="$sdk\platform-tools\adb.exe"
$source=(Get-Content -Raw -LiteralPath "$root\viewers\RemoteHome.cs").Replace("`r","")
$loop=[regex]::Match($source,'(?ms)^while true; do\n    record=\$\(timeout 2 od .*?^done$').Value
if(!$loop -or $loop.Contains('/dev/input') -or $loop.Contains('getevent') -or !$loop.Contains('<&3')){
    throw 'Unexpected Home parser'
}
function New-SampleRecord([int]$Second,[int]$Ms,[int]$Value,[int]$Code=172,[int]$Type=1){
    $ints=@($Second,($Ms*1000),($Type+($Code -shl 16)),$Value)
    $result=foreach($i in $ints){
        foreach($b in [BitConverter]::GetBytes([int]$i)){
            '\'+[Convert]::ToString($b,8).PadLeft(3,'0')
        }
    }
    $result -join ''
}
function Test-SampleRecords([string]$Label,[string[]]$Samples,[int]$Expected){
    $script="printf '"+($Samples -join '')+"' | (exec 3<&0`necho READY`n"+$loop+"`n)"
    $actual=@(& $adb -s $Device shell -T $script)
    if(($actual -join ' ') -ne (@('READY')+@('OPEN')*$Expected -join ' ')){
        throw "$Label failed"
    }
    "Passed $Label"
}
Test-SampleRecords 'Home tap between ordinary remote events' @(
    New-SampleRecord 1 15 1 106
    New-SampleRecord 1 20 1
    New-SampleRecord 1 40 0 0 0
    New-SampleRecord 1 80 0
    New-SampleRecord 1 120 0 106
) 1
Test-SampleRecords 'bounce and later deliberate tap' @(
    New-SampleRecord 2 10 1
    New-SampleRecord 2 60 0
    New-SampleRecord 2 90 1
    New-SampleRecord 2 125 0
    New-SampleRecord 2 450 1
    New-SampleRecord 2 585 0
) 2
Test-SampleRecords 'hold, repeat, stray release, Menu and other event types' @(
    New-SampleRecord 4 10 0
    New-SampleRecord 4 920 1
    New-SampleRecord 5 470 0
    New-SampleRecord 6 20 1
    New-SampleRecord 6 180 2
    New-SampleRecord 6 320 0
    New-SampleRecord 7 20 1 139
    New-SampleRecord 7 180 0 139
    New-SampleRecord 8 20 1 172 4
    New-SampleRecord 8 90 0 172 4
) 0
Test-SampleRecords 'timestamp rollover' @(
    New-SampleRecord 65535 985 1
    New-SampleRecord 65536 80 0
) 1
