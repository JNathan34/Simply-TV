#!/bin/sh
# Offline end-to-end checks. The mock bridge has no socket and cannot reach a TV.
set -eu
here=$(CDPATH='' cd -- "$(dirname -- "$0")" && pwd)
work=$(mktemp -d)
trap 'rm -f "$work/adb" "$work/setup.sh" "$work/services" "$work/state" "$work/actions" "$work/Simply-TV.apk" "$work/Simply-TV-Home-Button.apk" "$work/SHA256SUMS.txt" "$work/sleep"; rmdir "$work"' EXIT
cp "$here/../installer/setup.sh" "$work/"
cd "$work"
printf 'Launcher\n' >Simply-TV.apk
printf 'Helper\n' >Simply-TV-Home-Button.apk
if command -v sha256sum >/dev/null; then sha256sum ./*.apk | sed 's| [* ]\./|  |' >SHA256SUMS.txt
else shasum -a 256 ./*.apk | sed 's| [* ]\./|  |' >SHA256SUMS.txt; fi
cat >adb <<'MOCK'
#!/bin/sh
set -eu
if [ "$1" = connect ]; then [ "$2" = '192.168.1.25:5555' ] || exit 2; exit 0; fi
[ "$1" = -s ] && [ "$2" = '192.168.1.25:5555' ] || exit 3
shift 2
printf '%s\n' "$*" >>actions
case "$*" in
 'get-state') echo device ;;
 'shell getprop ro.product.model') echo "${MODEL:-AFTKA}" ;;
 'shell getprop ro.build.version.sdk') echo 28 ;;
 'shell pm path '*) echo "package:/data/app/${2##* }-sample/base.apk" ;;
 'install -r '*) [ -s "$3" ] ;;
 'shell sha256sum '*homekey*) awk '$2=="Simply-TV-Home-Button.apk"{print $1}' SHA256SUMS.txt ;;
 'shell sha256sum '*) awk '$2=="Simply-TV.apk"{print $1}' SHA256SUMS.txt ;;
 'shell settings get secure enabled_accessibility_services') cat services ;;
 'shell settings get secure accessibility_enabled') cat state ;;
 'shell settings put secure enabled_accessibility_services '*) printf '%s\n' "$*" | cut -d"'" -f2 >services ;;
 'shell settings put secure accessibility_enabled '*) printf '%s\n' "${2##* }" >state ;;
 'shell settings delete secure enabled_accessibility_services') echo null >services ;;
 'shell input keyevent 3'|'shell am start -W -n uk.plexpoint.tvhome/.Home') ;;
 'shell dumpsys window windows | grep -m 1 mCurrentFocus') echo 'pkg uk.plexpoint.tvhome/.Home' ;;
 *) exit 9 ;;
esac
MOCK
chmod +x adb
PATH="$work:$PATH"
export PATH
# Skip real wait periods when exercising the mock bridge.
printf '#!/bin/sh\nexit 0\n' >sleep
chmod +x sleep
ip=192.168.1.25
target=uk.plexpoint.homekey/.HomeRedirect
peers='org.test/.Voice:com.read/com.read.Reader$Service'
printf '%s\n' "$peers" >services
echo 1 >state
printf 'y\n' | sh setup.sh install "$ip" >/dev/null
[ "$(cat services)" = "$peers:$target" ]
[ "$(grep -c '^install -r ' actions)" = 2 ]
printf 'y\n' | sh setup.sh install "$ip" >/dev/null
[ "$(cat services)" = "$peers:$target" ]
sh setup.sh restore "$ip" >/dev/null
[ "$(cat services)" = "$peers" ]
[ "$(cat state)" = 1 ]
echo null >services
echo 0 >state
printf 'y\n' | sh setup.sh install "$ip" >/dev/null
[ "$(cat services)" = "$target" ]
[ "$(cat state)" = 1 ]
sh setup.sh restore "$ip" >/dev/null
[ "$(cat services)" = null ]
[ "$(cat state)" = 0 ]
: >actions
printf 'n\n' | sh setup.sh install "$ip" >/dev/null
[ "$(grep -c '^install -r ' actions)" = 1 ]
[ "$(grep -c 'settings put' actions || true)" = 0 ]
for bad in '192.168.1.9:5555' 'example.org' '127.0.0.1' '168.0.0.1' '172.32.0.1' '192.168.256.1' '192.168.1.1;echo'; do
    if sh setup.sh restore "$bad" >/dev/null 2>&1; then exit 11; fi
done
if MODEL=phone sh setup.sh restore "$ip" >/dev/null 2>&1;then exit 12;fi
echo 'bad; service' >services
if sh setup.sh restore "$ip" >/dev/null 2>&1;then exit 13;fi
printf 'unexpected' >>Simply-TV.apk
if sh setup.sh app-only "$ip" >/dev/null 2>&1;then exit 14;fi
echo 'Portable install, repeat install, app-only, restore, preservation, address, model, settings and integrity tests passed.'
