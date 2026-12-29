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
}

// The TV cannot supply a command, target device, profile ID or package name.
internal sealed class Bridge(Pairing pair)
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
    async Task<Dictionary<string,string>> OfferedApps(){
        var available=await Shell("cmd package query-activities --components --user 0 -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER");
        var installed=await Shell($"pm list packages --user {pair.Second}");
        if(!installed.Split('\n').Any(line=>line.Trim()=="package:"+App))return new();
        return Catalogue.Offers(available,installed);
    }
    // One ADB stream, no port forwards, polling shell commands, keystrokes or logs.
    internal async Task<bool> Wait(int from,Action connected,CancellationToken cancel)
    {
        string nonce=Convert.ToHexStringLower(RandomNumberGenerator.GetBytes(16));
        string uri=$"content://{App}.viewers/v1/{pair.Role(from)}/{nonce}";
        Dictionary<string,string> offers=new();
        if(from==pair.Second){
            try{offers=await OfferedApps();}
            catch(IOException){ /* An unavailable catalogue must not block a return to main. */ }
            catch(OperationCanceledException)when(!cancel.IsCancellationRequested){}
            if(offers.Count>0)uri+="/"+string.Join(".",offers.Keys);
        }
        cancel.ThrowIfCancellationRequested();
        using var p=Start("-s",pair.Target,"shell","-T","content","read","--user",from.ToString(),"--uri",uri);
        try{
            _=p.StandardError.ReadToEndAsync();
            bool ready=false;
            while(true){
                string? line=await p.StandardOutput.ReadLineAsync(cancel).AsTask().WaitAsync(TimeSpan.FromSeconds(16),cancel);
                if(!ready&&line=="READY "+nonce){ready=true;connected();continue;}
                if(ready&&line==".")continue;
                if(ready&&line=="SWITCH "+nonce){cancel.ThrowIfCancellationRequested();return true;}
                if(ready&&from==pair.Second&&Catalogue.Match(line,nonce,offers) is string pkg){
                    cancel.ThrowIfCancellationRequested();
                    if(await Check()!=pair.Second||!(await OfferedApps()).ContainsValue(pkg)||
                        !await Focused(pair.Second))throw new InvalidDataException();
                    cancel.ThrowIfCancellationRequested();
                    // Only this viewer, only a package already present. No APK
                    // downloads, -g, user data access or changes to the owner.
                    await Shell($"cmd package install-existing --user {pair.Second} {pkg}",14);
                    return false;
                }
                throw new IOException("Viewer connection closed.");
            }
        }finally{CloseClient(p);}
    }
    internal async Task Open(int id)
    {
        if(await Check()!=id)throw new InvalidDataException();
        var output=await Shell($"am start -W --user {id} -n {App}/.Home --ez viewer_arrival true",18);
        if(!output.Contains("Status: ok",StringComparison.OrdinalIgnoreCase))throw new IOException();
        for(int tries=0;tries<6;tries++){
            if(await Focused(id))return;
            await Task.Delay(500);
        }
        throw new IOException("Home unavailable.");
    }
    async Task<bool> Focused(int id){
        string activity=await Shell("dumpsys activity activities | grep mResumedActivity | head -1");
        return activity.Contains($" u{id} {App}/.Home ");
    }
    async Task Change(int id)
    {
        pair.Role(id);
        await Shell($"am switch-user {id}");
        for(int i=0;i<16;i++){
            await Task.Delay(450);
            if(await Shell("am get-current-user")==id.ToString())return;
        }
        throw new IOException("Switch timed out.");
    }
    internal async Task Return()
    {
        if(await Check()==pair.Second)await Change(0);
        await Open(0);
    }
    internal async Task Switch(int from)
    {
        int target=pair.Other(from);
        if(await Check()!=from||!await Focused(from))throw new InvalidDataException();
        if(target==0){await Return();return;}
        // Warm the second user behind the original Home. Do not change
        // the foreground until Android can resolve the actual TV launcher.
        if(await Shell($"am get-started-user-state {target} 2>/dev/null || true")!="RUNNING_UNLOCKED"){
            await Shell($"am start-user {target}",20);
            for(int i=0;i<20;i++){
                if(await Shell($"am get-started-user-state {target} 2>/dev/null || true")=="RUNNING_UNLOCKED")break;
                await Task.Delay(450);
            }
            if(await Shell($"am get-started-user-state {target} 2>/dev/null || true")!="RUNNING_UNLOCKED")
                throw new IOException("Second viewer did not start.");
        }
        string entry=await Shell($"cmd package resolve-activity --brief --user {target} -a android.intent.action.MAIN -c android.intent.category.LEANBACK_LAUNCHER -p {App}");
        if(!entry.Contains(App+"/.Home")||await Check()!=from||!await Focused(from))throw new InvalidDataException();
        try{
            await Change(target);
            await Open(target);
        }catch{
            if(await Check()==target)await Return();
            throw;
        }
    }
}
