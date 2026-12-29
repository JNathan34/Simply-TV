using System.Diagnostics;
using System.Globalization;
using System.Net;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace SimplyTV.Viewers;

internal record Pairing(string Address, string SerialHash, int Second, string Label)
{
    internal static readonly string Folder = Path.Combine(
        Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"Simply TV","Viewers");
    internal static string Config => Path.Combine(Folder,"pairing.json");
    internal static string State => Path.Combine(Folder,"status.txt");
    internal string Target => Address+":5555";
    public bool RemoteHome { get; init; }
    // A pairing created for the second viewer never enables the main
    // viewer's remote automatically when the controller is upgraded.
    public bool MainHome { get; init; }
    internal void SaveRemote(bool main,bool enable){
        var disk=Load();
        if(disk.Address!=Address||disk.Second!=Second||disk.SerialHash!=SerialHash||disk.Label!=Label)
            throw new InvalidDataException("TV changed.");
        string tmp=Config+"."+Guid.NewGuid().ToString("N")+".tmp";
        try{
            File.WriteAllText(tmp,JsonSerializer.Serialize(new {Address,SerialHash,Second,Label,
                RemoteHome=main?disk.RemoteHome:enable,MainHome=main?enable:disk.MainHome}));
            File.Move(tmp,Config,true);
        }finally{if(File.Exists(tmp))File.Delete(tmp);}
    }
    internal static Pairing Load()
    {
        var pair=JsonSerializer.Deserialize<Pairing>(File.ReadAllText(Config));
        if(pair==null||!pair.Valid())throw new InvalidDataException("Invalid pairing.");
        return pair;
    }
    internal bool Valid()
    {
        if(!IPAddress.TryParse(Address,out var ip)||ip.ToString()!=Address)return false;
        var b=ip.GetAddressBytes();
        return b.Length==4 && (b[0]==10 || b[0]==192&&b[1]==168 || b[0]==172&&b[1] is >=16 and <=31)
            && Second is >=10 and <=21474 && Regex.IsMatch(SerialHash??"",@"\A[A-F0-9]{64}\z")
            && Regex.IsMatch(Label??"",@"\ASimplyTV-[0-9a-f]{16}\z");
    }
    internal bool Matches(string serial,string users)
    {
        var hash=Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes(serial.Trim())));
        return Valid() && hash==SerialHash && Regex.IsMatch(users,
            @"UserInfo\{"+Second+":"+Regex.Escape(Label)+@":[a-fA-F0-9]+\}");
    }
    internal int Other(int from)=>from==0?Second:from==Second?0:throw new InvalidDataException();
    internal string Role(int user)=>user==0?"main":user==Second?"second":throw new InvalidDataException();
}

// Only known TV applications already launchable on the main viewer can
// be offered. Package names are constants on this PC, never TV input.
internal static class Catalogue
{
    private static readonly Dictionary<string,string> Apps = new(StringComparer.Ordinal) {
        ["netflix"]="com.netflix.ninja", ["youtube"]="com.amazon.firetv.youtube",
        ["plex"]="com.plexapp.android", ["prime"]="com.amazon.firebat",
        ["disney"]="com.disney.disneyplus", ["bbc"]="uk.co.bbc.iplayer",
        ["spotify"]="com.spotify.tv.android", ["ytmusic"]="com.google.android.youtube.tvmusic",
        ["twitch"]="tv.twitch.android.app", ["crunchyroll"]="com.crunchyroll.crunchyroid",
        ["tubi"]="com.tubitv", ["plezy"]="com.edde746.plezy", ["vlc"]="org.videolan.vlc",
        ["kodi"]="org.xbmc.kodi", ["itvx"]="air.ITVMobilePlayer",
        ["channel4"]="com.channel4.ondemand", ["channel5"]="com.mobileiq.demand5",
        ["appletv"]="com.apple.atve.amazon.appletv", ["now"]="com.bskyb.nowtv.beta",
        ["paramount"]="com.cbs.ca"
    };
    internal static Dictionary<string,string> Offers(string activities,string installed){
        var tv=activities.Split('\n').Select(s=>s.Trim().Split('/',2)).Where(parts=>parts.Length==2&&parts[1]!="")
            .Select(parts=>parts[0]).ToHashSet(StringComparer.Ordinal);
        var already=installed.Split('\n').Select(s=>s.Trim()).ToHashSet(StringComparer.Ordinal);
        return Apps.Where(app=>tv.Contains(app.Value)&&!already.Contains("package:"+app.Value))
            .ToDictionary(StringComparer.Ordinal);
    }
    internal static string? Match(string? message,string nonce,Dictionary<string,string> offers){
        foreach(var app in offers)if(message=="ADD "+app.Key+" "+nonce)return app.Value;
        return null;
    }
    internal static bool Package(string value)=>value.Length<=160&&
        Regex.IsMatch(value,@"\A[A-Za-z][A-Za-z0-9_]*(?:[.][A-Za-z][A-Za-z0-9_]*)+\z",RegexOptions.NonBacktracking);
    // Only launcher activities that the paired TV actually reports. Beyond
    // the named services, require an Amazon-installed, non-system app.
    internal static string[] Inventory(string activities,string stores,string installed){
        var eligible=Apps.Values.ToHashSet(StringComparer.Ordinal);
        foreach(string line in stores.Split('\n')){
            var fields=line.Split((char[]?)null,StringSplitOptions.RemoveEmptyEntries);
            if(fields.Length==2&&fields[0].StartsWith("package:",StringComparison.Ordinal)&&
                fields[1]=="installer=com.amazon.venezia")eligible.Add(fields[0][8..]);
        }
        foreach(string line in installed.Split('\n')){
            if(line.Trim().StartsWith("package:",StringComparison.Ordinal))eligible.Remove(line.Trim()[8..]);
        }
        eligible.ExceptWith(["uk.plexpoint.tvhome","uk.plexpoint.homekey","com.amazon.venezia","com.android.vending"]);
        return activities.Split('\n').Select(s=>s.Trim().Split('/',2)).Where(parts=>parts.Length==2&&
                parts[1]!=""&&Package(parts[0])&&eligible.Contains(parts[0])).Select(parts=>parts[0])
            .Distinct(StringComparer.Ordinal).Order(StringComparer.Ordinal).Take(160).ToArray();
    }
    // Resolve a single use session handle against a PC-built snapshot. Never
    // insert a value received from the launcher into an adb shell command.
    internal static string Handle(string nonce,string pkg)=>Convert.ToBase64String(
        SHA256.HashData(Encoding.ASCII.GetBytes("Simply TV viewer\n"+nonce+"\n"+pkg)))
        .TrimEnd('=').Replace('+','-').Replace('/','_');
    internal static string? Selection(string? line,string nonce,string[] packages){
        if(line==null||!line.StartsWith("LOCAL ",StringComparison.Ordinal))return null;
        foreach(string pkg in packages)if(line=="LOCAL "+Handle(nonce,pkg)+" "+nonce)return pkg;
        return null;
    }
}

// The TV cannot supply a command, target device, profile ID or package name.
internal sealed partial class Bridge(Pairing pair)
{
    const string App="uk.plexpoint.tvhome";
    readonly string adb=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),
        "Android","Sdk","platform-tools","adb.exe");
    Process Start(params string[] args)
    {
        var info=new ProcessStartInfo(adb){UseShellExecute=false,CreateNoWindow=true,
            RedirectStandardOutput=true,RedirectStandardError=true,WorkingDirectory=Path.GetDirectoryName(adb)!};
        foreach(var arg in args)info.ArgumentList.Add(arg);
        return Process.Start(info)??throw new IOException();
    }
    static void CloseClient(Process process)
    {
        // The one-shot content reader may exit between HasExited and Kill.
        // Only this process belongs to us. The shared adb server stays up.
        try{if(!process.HasExited)process.Kill();}
        catch(InvalidOperationException)when(process.HasExited){}
        catch(System.ComponentModel.Win32Exception)when(process.HasExited){}
    }
    async Task<string> Run(int seconds,params string[] args)
    {
        using var p=Start(args);
        using var timeout=new CancellationTokenSource(TimeSpan.FromSeconds(seconds));
        try{
            Task<string> output=p.StandardOutput.ReadToEndAsync(timeout.Token);
            var error=p.StandardError.ReadToEndAsync(timeout.Token);
            await p.WaitForExitAsync(timeout.Token);
            await error;
            if(p.ExitCode!=0)throw new IOException();
            return (await output).Trim();
        }finally{CloseClient(p);}
    }
    Task<string> Shell(string command,int seconds=9)=>Run(seconds,"-s",pair.Target,"shell",command);
    internal async Task<int> Check()
    {
        if(!pair.Valid())throw new InvalidDataException();
        string data;
        try{data=await Shell("getprop ro.serialno; am get-current-user; pm list users");}
        catch(IOException){
            await Run(9,"connect",pair.Target);
            data=await Shell("getprop ro.serialno; am get-current-user; pm list users");
        }
        string[] lines=data.Replace("\r","").Split('\n',3);
        if(lines.Length!=3||!pair.Matches(lines[0],lines[2])||
            !int.TryParse(lines[1].Trim(),NumberStyles.None,CultureInfo.InvariantCulture,out int id))
            throw new InvalidDataException("Pairing no longer matches");
        pair.Role(id);
        return id;
    }
    sealed record Listings(Dictionary<string,string> Popular,string[] All);
    async Task<Listings> OfferedApps(){
        const string query="cmd package query-activities --components --user 0 -a android.intent.action.MAIN -c android.intent.category.";
        string data=await Shell(query+"LEANBACK_LAUNCHER && "+query+"LAUNCHER && echo _SPLIT_ && "+
            "pm list packages -3 -i --user 0 && echo _SPLIT_ && pm list packages --user "+pair.Second);
        string[] parts=data.Replace("\r","").Split("\n_SPLIT_\n");
        if(parts.Length!=3||!parts[2].Split('\n').Any(line=>line.Trim()=="package:"+App))throw new IOException();
        return new(Catalogue.Offers(parts[0],parts[2]),Catalogue.Inventory(parts[0],parts[1],parts[2]));
    }
    internal static string Shelf(Pairing pairing,string nonce,string[] packages){
        if(!pairing.Valid()||!Regex.IsMatch(nonce,@"\A[0-9a-f]{32}\z")||packages.Length>160||
            !packages.All(Catalogue.Package))throw new InvalidDataException();
        string uri=$"content://{App}.viewers/shelf/{nonce}";
        string list=packages.Length==0?"-":string.Join(",",packages);
        return $"[ \"$(am get-current-user)\" = \"{pairing.Second}\" ] || exit 1; "+
            $"content read --user 0 --uri {uri}/{list} | content write --user {pairing.Second} --uri {uri} >/dev/null";
    }
    // Names, pictures and the selected account stay on the TV. Connect two
    // shell-only provider streams inside Android, never through PC stdout.
    internal static string Relay(Pairing pairing,int from,string nonce,bool choose){
        if(!pairing.Valid()||!Regex.IsMatch(nonce,@"\A[0-9a-f]{32}\z"))throw new InvalidDataException();
        int other=pairing.Other(from);
        string root=$"content://{App}.viewers/";
        string op=choose?"choice":"cards";
        string uri=$"{root}{op}/{nonce}";
        string pipe=$"content read --user {(choose?from:other)} --uri {uri} | content write --user {(choose?other:from)} --uri {uri} >/dev/null";
        string check=$"[ \"$(am get-current-user)\" = \"{from}\" ] || exit 1; ";
        return check+pipe+(choose?$" && content read --user {other} --uri {root}ready/{nonce}":"");
    }
    async Task Warm(int target){
        if(target!=pair.Second)throw new InvalidDataException();
        await Shell($"am start-user {target}",20);
        for(int i=0;i<20;i++){
            if(await State(target)=="RUNNING_UNLOCKED")return;
            await Task.Delay(450);
        }
        throw new IOException("Second viewer did not start.");
    }
    Task<string> State(int target)=>Shell($"am get-started-user-state {target} 2>/dev/null || true");
    async Task<bool> LoadCards(int from,string nonce,bool requested,CancellationToken cancel){
        int other=pair.Other(from);
        if(await State(other)!="RUNNING_UNLOCKED"){
            // A cold user only needs to start when the picker is actually open.
            if(!requested||other!=pair.Second||await Check()!=from||!await Focused(from))return false;
            cancel.ThrowIfCancellationRequested();
            await Warm(other);
        }
        cancel.ThrowIfCancellationRequested();
        await Shell(Relay(pair,from,nonce,false),15);
        return true;
    }
    internal record Pick(string? Ticket);
    // One control stream. Only explicit choices request a switch or an app.
    internal async Task<Pick?> Wait(int from,Action connected,CancellationToken cancel)
    {
        string nonce=Convert.ToHexStringLower(RandomNumberGenerator.GetBytes(16));
        string version=await Shell($"dumpsys package {App} | grep -m1 'versionCode='");
        bool shared=int.TryParse(Regex.Match(version,@"versionCode=(\d+)").Groups[1].Value,out int code)&&code>=33;
        string uri=$"content://{App}.viewers/{(shared?"v2":"v1")}/{pair.Role(from)}/{nonce}";
        Listings offers=new(new(),[]);
        if(from==pair.Second){
            try{offers=await OfferedApps();}
            catch(IOException){ /* An unavailable catalogue must not block a return to main. */ }
            catch(OperationCanceledException)when(!cancel.IsCancellationRequested){}
            if(offers.Popular.Count>0)uri+="/"+string.Join(".",offers.Popular.Keys);
        }
        cancel.ThrowIfCancellationRequested();
        using var p=Start("-s",pair.Target,"shell","-T","content","read","--user",from.ToString(),"--uri",uri);
        try{
            _=p.StandardError.ReadToEndAsync();
            bool ready=false,listed=false;
            while(true){
                string? line=await p.StandardOutput.ReadLineAsync(cancel).AsTask().WaitAsync(TimeSpan.FromSeconds(16),cancel);
                if(!ready&&line=="READY "+nonce){
                    ready=true;connected();
                    if(shared)try{listed=await LoadCards(from,nonce,false,cancel);}
                    catch(IOException){ /* Retry when the picker opens. */ }
                    catch(OperationCanceledException)when(!cancel.IsCancellationRequested){}
                    if(shared&&from==pair.Second)try{await Shell(Shelf(pair,nonce,offers.All),15);}
                    catch(IOException){ /* The picker must still work without app artwork. */ }
                    catch(OperationCanceledException)when(!cancel.IsCancellationRequested){}
                    continue;
                }
                if(ready&&line==".")continue;
                if(ready&&shared&&line=="LIST "+nonce){
                    if(!listed)listed=await LoadCards(from,nonce,true,cancel);
                    continue;
                }
                if(ready&&line=="SWITCH "+nonce){cancel.ThrowIfCancellationRequested();return new Pick(null);}
                if(ready&&shared&&line=="PICK "+nonce){cancel.ThrowIfCancellationRequested();return new Pick(nonce);}
                if(ready&&from==pair.Second&&(Catalogue.Match(line,nonce,offers.Popular)??
                    (shared?Catalogue.Selection(line,nonce,offers.All):null)) is string pkg){
                    cancel.ThrowIfCancellationRequested();
                    if(!Catalogue.Package(pkg)||await Check()!=pair.Second||!(await OfferedApps()).All.Contains(pkg)||
                        !await Focused(pair.Second))throw new InvalidDataException();
                    cancel.ThrowIfCancellationRequested();
                    // Only this viewer, only a package already present. No APK
                    // downloads, -g, user data access or changes to the owner.
                    await Shell($"cmd package install-existing --user {pair.Second} {pkg}",14);
                    return null;
                }
                throw new IOException("Viewer connection closed.");
            }
        }finally{CloseClient(p);}
    }
    internal async Task Open(int id,bool arrival=true,CancellationToken cancel=default)
    {
        if(await Check()!=id)throw new InvalidDataException();
        cancel.ThrowIfCancellationRequested();
        var output=await Shell($"am start -W --user {id} -n {App}/.Home"+(arrival?" --ez viewer_arrival true":""),18);
        if(!output.Contains("Status: ok",StringComparison.OrdinalIgnoreCase))throw new IOException();
        await VerifyHome(id);
    }
    async Task VerifyHome(int id){
        for(int tries=0;tries<10;tries++){
            if(await Focused(id))return;
            await Task.Delay(360);
        }
        throw new IOException("Home unavailable.");
    }
    async Task<bool> Focused(int id){
        string activity=await Shell("dumpsys activity activities | grep mResumedActivity | head -1");
        return activity.Contains($" u{id} {App}/.Home ");
    }
    internal static string Handoff(Pairing pairing,int from,string? ticket){
        if(!pairing.Valid()||ticket!=null&&!Regex.IsMatch(ticket,@"\A[a-f0-9]{32}\z"))throw new InvalidDataException();
        int to=pairing.Other(from);
        string selection=ticket==null?"":" --es viewer_ticket "+ticket;
        // Keep the two actions on the same verified ADB transport. Launch as
        // soon as the OS confirms the new user, without a PC round trip or
        // waiting for the stock Home window to finish drawing.
        return $"[ \"$(am get-current-user)\" = \"{from}\" ] && am switch-user {to} || exit 1; "+
            "for i in 1 2 3 4 5 6 7 8 9 10 11 12 13 14 15 16 17 18 19 20; do "+
            $"if [ \"$(am get-current-user)\" = \"{to}\" ]; then "+
            $"am start --user {to} -f 0x10010000 -n {App}/.Home --ez viewer_arrival true{selection} || exit 2; "+
            "echo TARGET_OPEN; exit 0; fi; sleep 0.1; done; exit 3";
    }
    async Task ChangeAndOpen(int from,string? ticket){
        string result=await Shell(Handoff(pair,from,ticket),20);
        if(!result.EndsWith("TARGET_OPEN",StringComparison.Ordinal)||result.Contains("Error:")||
            await Check()!=pair.Other(from))throw new IOException("Could not open the selected profile.");
        await VerifyHome(pair.Other(from));
    }
    internal async Task Return()
    {
        if(await Check()==pair.Second)await ChangeAndOpen(pair.Second,null);
        else await Open(0);
    }
    internal async Task Switch(int from,Pick pick)
    {
        int target=pair.Other(from);
        if(await Check()!=from||!await Focused(from))throw new InvalidDataException();
        if(target==0&&pick.Ticket==null){await Return();return;}
        // Warm the second user behind the original Home. Do not change
        // the foreground until Android can resolve the actual TV launcher.
        if(await State(target)!="RUNNING_UNLOCKED")await Warm(target);
        string entry=await Shell($"cmd package resolve-activity --brief --user {target} -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -p {App}");
        if(pick.Ticket!=null&&await Shell(Relay(pair,from,pick.Ticket,true),14)!="READY "+pick.Ticket)
            throw new IOException("Profile unavailable.");
        if(!entry.Contains(App+"/.Home")||await Check()!=from||!await Focused(from))throw new InvalidDataException();
        try{
            await ChangeAndOpen(from,pick.Ticket);
        }catch{
            if(await Check()==target)await Return();
            throw;
        }
    }
}
