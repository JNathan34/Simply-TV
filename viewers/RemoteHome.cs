namespace SimplyTV.Viewers;

internal sealed partial class Bridge
{
    // Executed entirely on the Stick. Do not forward raw events, names or
    // timings. Only support the verified Bluetooth model and its exact map.
    // Bound every blocking read. Some Fire OS builds defer HUP until the
    // currently running child exits, even when adb has detached the PTY.
    internal static string HomeCommand(int id){
        if(id!=0&&(id<10||id>21474))throw new InvalidDataException();
        return $$"""
[ "$(am get-current-user)" = "{{id}}" ] || exit 1
grep -qE '^key[[:space:]]+172[[:space:]]+HOME([[:space:]]|$)' /system/usr/keylayout/Vendor_0171_Product_0421.kl || exit 2
device=$(getevent -pi 2>/dev/null | awk '
$1=="add" && $2=="device" { d=$NF; b=v=p=0 }
$1=="bus:" { b=($2=="0005") }
$1=="vendor" { v=($2=="0171") }
$1=="product" { p=($2=="0421") }
$0~/^ *name: *"Amazon Fire TV Remote" *$/ && b && v && p && d~/^\/dev\/input\/event[0-9]+$/ { path=d; n++ }
END { if(n==1) print path }')
[ -n "$device" ] || exit 3
# input_event uses a 16-byte record on this 32-bit Fire TV. Keep one
# descriptor open across reads. Reading a whole record avoids buffered
# lines arriving several presses late through getevent's stdout pipe.
[ "$(getprop ro.product.cpu.abi)" = "armeabi-v7a" ] || exit 4
exec 3<"$device" || exit 5
command -v timeout >/dev/null || exit 6
trap 'exit 0' HUP INT TERM
echo READY
while true; do
    record=$(timeout 2 od -An -tu2 -N16 <&3 2>/dev/null)
    case "$?" in
        124|142|143) [ -t 1 ] && continue; exit 0 ;;
        0) ;;
        *) exit 0 ;;
    esac
    set -- $record
    unset record
    [ "$#" -eq 8 ] || exit 0
    if [ "$5 $6" != "1 172" ]; then set --; continue; fi
    now=$(( $1 * 1000 + ($3 + 65536 * $4) / 1000 ))
    case "$7 $8" in
        "1 0") began=$now ;;
        "0 0")
            if [ -n "$began" ]; then
                duration=$(( (now-began+65536000)%65536000 ))
                gap=$(( (now-last+65536000)%65536000 ))
                if [ "$duration" -lt 550 ] && { [ -z "$last" ] || [ "$gap" -gt 320 ]; }; then
                    echo OPEN
                    last=$now
                fi
            fi
            began= ;;
        *) began= ;;
    esac
    set --
done
""".Replace("\r","");
    }

    internal async Task ListenHome(int id,Action<bool> available,CancellationToken cancel){
        if(id!=pair.Second&&id!=0)return;
        while(!cancel.IsCancellationRequested){
            try{
                if(await Check()!=id)return;
                cancel.ThrowIfCancellationRequested();
                using var remote=Start("-s",pair.Target,"shell","-tt","-n",HomeCommand(id));
                try{
                    using var stop=cancel.Register(()=>CloseClient(remote));
                    _=remote.StandardError.ReadToEndAsync();
                    bool ready=false;
                    while(true){
                        string? signal=await remote.StandardOutput.ReadLineAsync(cancel);
                        if(signal==null)break;
                        if(signal.Length==0)continue; // Some PTYs translate LF to CR CR LF.
                        if(!ready&&signal=="READY"){ready=true;available(true);continue;}
                        if(!ready||signal!="OPEN")break;
                        // Preserve normal Home PIN rules. A physical Home tap is
                        // not an arrival from the other viewer.
                        cancel.ThrowIfCancellationRequested();
                        await Open(id,false,cancel);
                    }
                }finally{CloseClient(remote);}
            }catch(OperationCanceledException)when(cancel.IsCancellationRequested){return;}
            catch(Exception ex)when(ex is IOException or InvalidDataException or OperationCanceledException
                or System.ComponentModel.Win32Exception or ObjectDisposedException){
                // A sleeping remote or offline TV must not block the switcher.
            }finally{available(false);}
            if(cancel.IsCancellationRequested)return;
            try{await Task.Delay(4000,cancel);}catch(OperationCanceledException){return;}
        }
    }
}
