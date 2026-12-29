#Requires -Version 7.4
# Explicit, one-time setup. No user is created unless -CreateSecondViewer is supplied.
param(
    [Parameter(Mandatory)][string]$Address,
    [string]$Controller=(Join-Path $PSScriptRoot 'Simply-TV-Viewers.exe'),
    [switch]$CreateSecondViewer
)
$ErrorActionPreference='Stop'
$PSNativeCommandUseErrorActionPreference=$true
$ip=[Net.IPAddress]::Parse($Address)
$bytes=$ip.GetAddressBytes()
if($ip.ToString() -cne $Address -or $bytes.Length -ne 4 -or !(
    $bytes[0] -eq 10 -or ($bytes[0] -eq 192 -and $bytes[1] -eq 168) -or
    ($bytes[0] -eq 172 -and $bytes[1] -in 16..31))){throw 'Use the local IPv4 address of your own TV.'}
$adb=Join-Path $env:LOCALAPPDATA 'Android\Sdk\platform-tools\adb.exe'
$target=$Address+':5555'
$folder=Join-Path $env:LOCALAPPDATA 'Simply TV\Viewers'
$config=Join-Path $folder 'pairing.json'
$exe=Join-Path $folder 'Simply-TV-Viewers.exe'
function Invoke-ViewerBridge { & $adb -s $target @args }
if(Test-Path -LiteralPath $config){throw 'A pairing already exists on this PC. Open Simply TV Viewers instead.'}
if(!(Test-Path -LiteralPath $Controller -PathType Leaf)){throw 'Build or provide Simply-TV-Viewers.exe first.'}
$null=& $adb connect $target
if((Invoke-ViewerBridge shell am get-current-user).Trim() -ne '0'){throw 'Start in the main Android user.'}
$users=@(Invoke-ViewerBridge shell pm list users | Where-Object {$_ -match 'UserInfo\{'})
if($users.Count -ne 1 -or $users[0] -notmatch 'UserInfo\{0:'){throw 'This setup is for a single-user device. Existing users were left untouched.'}
$hardware=(Invoke-ViewerBridge shell getprop ro.serialno).Trim()
if($hardware.Length -lt 7 -or $hardware -eq 'unknown'){throw 'Cannot verify a stable device identity.'}
$digest=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($hardware)))
$info=Invoke-ViewerBridge shell dumpsys package uk.plexpoint.tvhome
if(!($info -match 'uk\.plexpoint\.tvhome/\.ViewerLink:')){throw 'Install the viewer-enabled Simply TV APK first.'}
$list=@(Invoke-ViewerBridge shell pm list packages --user 0)
$apps=@('uk.plexpoint.tvhome','com.plexapp.android','com.amazon.firetv.youtube') | Where-Object {"package:$_" -in $list}
if($apps -notcontains 'uk.plexpoint.tvhome'){throw 'Install Simply TV for the main user first.'}
Write-Output "Eligible packages in the new user $($apps -join ', ')"
if(!$CreateSecondViewer){Write-Output 'Checks passed. No changes made.';return}
New-Item -ItemType Directory -Path $folder -Force | Out-Null
$controllerPath=(Resolve-Path -LiteralPath $Controller).Path
if($controllerPath -ne $exe){Copy-Item -LiteralPath $controllerPath -Destination $exe}
$test=Start-Process -FilePath $exe -ArgumentList '--self-test' -WindowStyle Hidden -Wait -PassThru
if($test.ExitCode -ne 0){throw 'Controller self-test failed.'}
$label='SimplyTV-'+[Guid]::NewGuid().ToString('N').Substring(0,16)
function Find-NewViewer {
    foreach($entry in Invoke-ViewerBridge shell pm list users){
        if($entry -match ('UserInfo\{(\d+):'+$label+':[a-fA-F0-9]+\}')){return [int]$Matches[1]}
    }
    return -1
}
function Confirm-ViewerDevice {
    if((Invoke-ViewerBridge shell getprop ro.serialno).Trim() -cne $hardware -or
        (Invoke-ViewerBridge shell am get-current-user).Trim() -ne '0'){throw 'TV or current user changed. Stopped.'}
}
Confirm-ViewerDevice
$saved=$false
try{
    $null=Invoke-ViewerBridge shell pm create-user $label
    $second=Find-NewViewer
    if($second -lt 10 -or $second -gt 21474){throw 'Android did not create the requested system user.'}
    foreach($app in $apps){
        Confirm-ViewerDevice
        if((Find-NewViewer) -ne $second){throw 'New user identity changed.'}
        $null=Invoke-ViewerBridge shell cmd package install-existing --user $second $app
        $record=@(Invoke-ViewerBridge shell pm list packages -U --user $second $app |
            Where-Object {$_ -match "^package:$([regex]::Escape($app)) uid:"})
        if($record.Count -ne 1 -or $record[0] -notmatch 'uid:([0-9]+)' -or [math]::Floor([int]$Matches[1]/100000) -ne $second){
            throw "Could not verify the second copy of $app."
        }
    }
    Confirm-ViewerDevice
    if((Find-NewViewer) -ne $second){throw 'New user identity changed.'}
    $json=[ordered]@{Address=$Address;SerialHash=$digest;Second=$second;Label=$label}|ConvertTo-Json
    $private=Join-Path $folder "$label.tmp"
    [IO.File]::WriteAllText($private,$json)
    [IO.File]::Move($private,$config,$false)
    $saved=$true
    try{
        $path=Join-Path ([Environment]::GetFolderPath('Programs')) 'Simply TV Viewers.lnk'
        if(!(Test-Path -LiteralPath $path)){
            $link=(New-Object -ComObject WScript.Shell).CreateShortcut($path)
            $link.TargetPath=$exe
            $link.WorkingDirectory=$folder
            $link.Description='Switch between separate app sign-ins on your TV'
            $link.IconLocation=$exe+',0'
            $link.Save()
        }
    }catch{Write-Warning 'The Start menu shortcut was unavailable. Open the controller from its folder.'}
    Write-Output "Created a separate Android user $second. Launch $exe to enable the TV switch."
}finally{
    if(!$saved){
        Confirm-ViewerDevice
        $created=Find-NewViewer
        if($created -ge 10 -and $created -le 21474 -and $created -eq (Find-NewViewer)){
            # Only this invocation's empty, never-started user can be rolled back.
            Invoke-ViewerBridge shell pm remove-user $created
        }
    }
}
