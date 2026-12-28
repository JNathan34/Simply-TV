#!/bin/sh
# Run with sh setup.sh [install|app-only|restore] [Fire-TV-IP]
# Connects to the single address you supply. No root or factory reset.
set -eu
cd "$(dirname "$0")"
die() { printf '%s\n' "$1" >&2; exit 1; }
mode=${1:-install}
case $mode in install|app-only|restore) ;; *) die 'Choose install, app-only or restore.' ;; esac
command -v adb >/dev/null 2>&1 || die 'Install Android SDK Platform Tools first and put adb on your PATH. See INSTALL.md.'
printf '%s\n' 'Simply TV   •   Fire TV setup' \
 'Turn on Settings → My Fire TV → Developer Options → ADB Debugging.' \
 'Find the IP address in My Fire TV → About → Network.'
ip=${2:-}
if [ -z "$ip" ]; then printf 'Fire TV IP address: '; IFS= read -r ip; fi
case $ip in ''|*[!0-9.]*) die 'Enter the TV’s local IPv4 address.' ;; esac
printf '%s\n' "$ip" | awk -F. '
    NF!=4 {exit 1}
    {for(i=1;i<=4;i++) if($i=="" || $i>255 || $i~/^0[0-9]/)exit 1}
    !($1==10||($1==192&&$2==168)||($1==172&&$2>=16&&$2<=31)){exit 1}
' || die 'Enter the TV’s local IPv4 address.'
device="$ip:5555"
main=uk.plexpoint.tvhome
helper=uk.plexpoint.homekey
service="$helper/.HomeRedirect"
bridge() { adb -s "$device" "$@"; }
tv() { bridge shell "$1" | tr -d '\r'; }
checksum() {
    if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | awk '{print $1}'
    else shasum -a 256 "$1" | awk '{print $1}'; fi
}
install_apk() {
    [ -f "$1" ] || die "Missing $1. Extract the ZIP first."
    actual=$(checksum "$1")
    expected=$(awk -v name="$1" '$2==name {print tolower($1)}' SHA256SUMS.txt)
    [ -n "$actual" ] && [ "$actual" = "$expected" ] || die "Checksum failed for $1."
    printf 'Installing %s…\n' "$1"
    bridge install -r "$1" || die 'Install failed. Check free space and the current app version.'
    remote=$(tv "pm path $2" | sed -n 's/^package://p')
    case "$remote" in *[!a-zA-Z0-9_./~+=-]*|'') die 'Unexpected package path.' ;; /data/app/*/base.apk) ;; *) die 'Package unavailable.' ;; esac
    installed=$(tv "sha256sum '$remote'" | awk '{print $1}')
    [ "$actual" = "$installed" ] || die 'Installed app verification failed.'
}
if [ "$mode" = install ]; then
    printf '%s\n' 'This installs Simply TV and enables an offline accessibility helper for all TV profiles.' \
     'Android sends it keys across apps. It checks only Menu, forwards all keys and saves none.' \
     'It detects the Amazon Home window without reading screens. Choose app-only to skip it.'
    printf 'Enable Home and hold-Menu shortcuts and test Home? [y/N] '
    IFS= read -r answer
    case "$answer" in y|Y|yes|YES) ;; *) mode=app-only ;; esac
fi
printf '%s\n' 'Choose Allow on the TV if prompted.'
adb connect "$device"
attempt=0
until [ "$(bridge get-state 2>/dev/null || true)" = device ]; do
    attempt=$((attempt+1))
    [ "$attempt" -lt 60 ] || die 'TV unavailable. Check the network and ADB permission.'
    sleep 1
done
case $(tv 'getprop ro.product.model') in AFT*) ;; *) die 'This installer needs an Android-based Fire TV.' ;; esac
sdk=$(tv 'getprop ro.build.version.sdk')
case $sdk in ''|*[!0-9]*) die 'Could not check Fire OS.' ;; esac
[ "$sdk" -ge 26 ] && [ -n "$(tv 'pm path com.amazon.tv.launcher')" ] || die 'This TV is incompatible.'
if [ "$mode" != restore ]; then install_apk Simply-TV.apk "$main"; fi
if [ "$mode" = install ]; then install_apk Simply-TV-Home-Button.apk "$helper"; fi

read_services() { tv 'settings get secure enabled_accessibility_services'; }
write_services() {
    if [ -n "$1" ] && [ "$1" != null ]; then tv "settings put secure enabled_accessibility_services '$1'"
    else tv 'settings delete secure enabled_accessibility_services' >/dev/null; fi
}
change_home() {
    old=$(read_services)
    case $old in *[!a-zA-Z0-9_./:\$]*|'') die 'Could not read accessibility services safely.' ;; esac
    previous=$(tv 'settings get secure accessibility_enabled')
    case $previous in 0|1|null) ;; *) die 'Could not read accessibility state.' ;; esac
    other=$(printf '%s\n' "$old" | awk -F: -v short="$service" -v long="$helper/$helper.HomeRedirect" '
        {for(i=1;i<=NF;i++){
          if($i==""||$i=="null"||$i==short||$i==long)continue
          if($i!~/^[a-zA-Z0-9_.]+\/[a-zA-Z0-9_.$]+$/)exit 2
          printf "%s%s",sep,$i;sep=":"
        }}') || die 'Unrecognised service list. Nothing changed.'
    new=$other; target=$previous
    if [ "$mode" = install ]; then
        new="${other:+$other:}$service"; target=1
    elif [ "$old" = null ] || [ "$old" = "$new" ]; then return
    elif [ -z "$new" ]; then target=0; fi
    [ "$(read_services)" = "$old" ] || die 'Settings changed while reading. Please try again.'
    rebind=0
    if [ "$mode" = install ] && [ "$old" != "${other:-null}" ]; then
        # Fire OS 7 can keep a running helper's old permissions after an APK update.
        # Rebind our entry only and preserve any other accessibility services.
        write_services "$other"
        sleep 1
        [ "$(read_services)" = "${other:-null}" ] || die 'Services changed while updating. Please retry.'
        rebind=1
    fi
    if ! write_services "$new"; then
        if [ "$rebind" = 1 ] && [ "$(read_services)" = "${other:-null}" ]; then write_services "$old"; fi
        die 'Could not apply the shortcut. Check the connection and try again.'
    fi
    if [ "$rebind" = 1 ] || [ "$target" != "$previous" ]; then tv "settings put secure accessibility_enabled $target"; fi
    sleep 2
    current=$(read_services)
    wanted=${new:-null}
    flag=$(tv 'settings get secure accessibility_enabled')
    if [ "$current" != "$wanted" ] || [ "$flag" != "$target" ]; then
        if [ "$current" = "$wanted" ]; then write_services "$old"; fi
        if [ "$flag" = "$target" ] && [ "$target" != "$previous" ] && [ "$(read_services)" = "$old" ]; then
            if [ "$previous" = null ]; then tv 'settings delete secure accessibility_enabled'
            else tv "settings put secure accessibility_enabled $previous"; fi
        fi
        die 'Fire OS did not accept the Home setting. See INSTALL.md.'
    fi
}
if [ "$mode" != app-only ]; then change_home; fi
if [ "$mode" = restore ]; then
    printf '%s\n' 'Simply TV Home redirect is off. Your apps and data are still installed.'
    exit 0
fi
bridge shell "am start -W -n $main/.Home" >/dev/null
if [ "$mode" = install ]; then
    printf '%s\n' 'Testing Home…'
    sleep 1
    bridge shell input keyevent 3
    sleep 2
    count=0
    until tv 'dumpsys window windows | grep -m 1 mCurrentFocus' | grep -Fq "$main/"; do
        count=$((count+1))
        [ "$count" -le 6 ] || die 'Installed. Home did not return to Simply TV. See INSTALL.md.'
        sleep 1
    done
    printf '%s\n' 'Home opened Simply TV.'
fi
printf '%s\n' 'Ready. Press Menu on the top bar and open the cog to customise your TV. You can turn ADB debugging off now.'
