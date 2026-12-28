using System.Diagnostics;
using System.IO;
using System.Net;
using System.Text.RegularExpressions;

namespace SimplyTV;

internal sealed partial class Bridge
{
    internal const string App="uk.plexpoint.tvhome", Helper="uk.plexpoint.homekey";
    internal const string Service=Helper+"/.HomeRedirect";
    internal const string Launcher=App+"/.Home";
    private const string Accessibility="enabled_accessibility_services";
    readonly string adb, serial;
    readonly IProgress<string> report;

    internal Bridge(string tool,string ip,IProgress<string> progress) {
        adb=tool; serial=Address(ip);report=progress;
    }

    internal static string Address(string input)
    {
        input=input.Trim();
        if(IPAddress.TryParse(input,out var parsed) && parsed.ToString()==input) {
            var b=parsed.GetAddressBytes();
            if(b.Length==4 && (b[0]==10 || (b[0]==192 && b[1]==168) ||
                    (b[0]==172 && b[1] is >=16 and <=31))) return input+":5555";
        }
        throw new SetupError("Enter the local IPv4 address from the Network screen on your Fire TV.");
    }

    async Task<string> Run(int seconds,bool tolerate,params string[] args)
    {
        var start=new ProcessStartInfo(adb) {
            WorkingDirectory=Path.GetDirectoryName(adb)!,
            UseShellExecute=false,CreateNoWindow=true,
            RedirectStandardError=true,RedirectStandardOutput=true
        };
        foreach(var a in args)start.ArgumentList.Add(a);
        using var child=Process.Start(start) ?? throw new SetupError("Couldn’t start Android Platform Tools.");
        using var timeout=new CancellationTokenSource(TimeSpan.FromSeconds(seconds));
        try {
            var output=child.StandardOutput.ReadToEndAsync(timeout.Token);
            var errors=child.StandardError.ReadToEndAsync(timeout.Token);
            await child.WaitForExitAsync(timeout.Token);
            string stdout=(await output).Trim();
            string stderr=(await errors).Trim();
            if(child.ExitCode!=0 && !tolerate){
                if(stderr.Contains("unauthorized",StringComparison.OrdinalIgnoreCase))
                    throw new SetupError("Allow this computer on the TV, then try again.");
                throw new SetupError("The TV didn’t accept a command. Check ADB debugging and try again.");
            }
            return tolerate ? (stdout+"\n"+stderr).Trim() : stdout;
        } catch(OperationCanceledException){
            if(!child.HasExited)child.Kill();
            throw new SetupError("The TV didn’t answer in time. Wake it, check the address and try again.");
        }
    }
    Task<string> Adb(params string[] args) => Run(30,false,["-s",serial,..args]);
    Task<string> Shell(string command) => Adb("shell",command);

    internal async Task Connect()
    {
        report.Report("Connecting to your TV. Choose Allow on the TV when asked.");
        string msg=await Run(20,true,"connect",serial);
        if (!msg.Contains("connected",StringComparison.OrdinalIgnoreCase) &&
            !msg.Contains("authenticate",StringComparison.OrdinalIgnoreCase) &&
            !msg.Contains("unauthorized",StringComparison.OrdinalIgnoreCase))
            throw new SetupError("Can’t reach that TV. Check its IP, ADB debugging and that both devices are on the same Wi-Fi.");
        var until=DateTime.UtcNow.AddSeconds(75);
        for(;;) {
            var state=await Run(9,true,"-s",serial,"get-state");
            if(state=="device")break;
            if(DateTime.UtcNow>=until)throw new SetupError("The TV didn’t approve the connection. Choose Allow on the TV and retry.");
            report.Report("Waiting for approval. Choose Allow on the TV.");
            await Task.Delay(1100);
            if (!state.Contains("unauthorized",StringComparison.OrdinalIgnoreCase))
                await Run(12,true,"connect",serial);
        }
        string model=await Shell("getprop ro.product.model");
        if(!Regex.IsMatch(model,@"^AFT[A-Za-z0-9_-]+$") ||
            !int.TryParse(await Shell("getprop ro.build.version.sdk"),out int sdk)||sdk<26 ||
            !(await Shell("pm path com.amazon.tv.launcher")).StartsWith("package:"))
            throw new SetupError("Use a Fire TV running Android-based Fire OS 7 or later. This setup can’t install on Vega OS or older software.");
        report.Report("Connected to Fire TV. Checking the setup…");
    }

    internal async Task Verify(string package,string asset)
    {
        var rows=(await Shell("pm path "+package)).Split('\n',StringSplitOptions.TrimEntries);
        if(rows.Length!=1||!Regex.IsMatch(rows[0],@"^package:/data/app/(?:[a-zA-Z0-9_~+=.-]+/)?"+
                Regex.Escape(package)+@"[-A-Za-z0-9_~+=.]+/base\.apk$"))
            throw new SetupError("Install this version of Simply TV first, then try again.");
        string path=rows[0]["package:".Length..];
        string value=await Shell("sha256sum '"+path+"'");
        string actual=value.Split(' ')[0];
        if(!Payload.Expected(asset).Equals(actual,StringComparison.OrdinalIgnoreCase))
            throw new SetupError("The installed APK doesn’t match this download. Install from this copy of Setup first.");
    }

    async Task InstallOne(Payload payload,string package,string asset)
    {
        string result=await Run(210,true,"-s",serial,"install","-r",payload[asset]);
        if(!result.Split('\n',StringSplitOptions.TrimEntries).Contains("Success")){
            if(result.Contains("UPDATE_INCOMPATIBLE")||result.Contains("SIGNATURE"))
                throw new SetupError("A different signing key is already installed. Your app data was kept. See the update guide.");
            if(result.Contains("VERSION_DOWNGRADE"))throw new SetupError("The TV already has a newer release. Download its matching setup.");
            if(result.Contains("INSUFFICIENT_STORAGE"))throw new SetupError("Free some space on the TV, then retry.");
            throw new SetupError("Installation failed. Check the TV for a prompt and see the troubleshooting guide.");
        }
        await Verify(package,asset);
    }

    internal static string Services(string value,bool enable)
    {
        List<string> names=[];
        if(value is not ("" or "null")){
            foreach(var item in value.Split(':',StringSplitOptions.RemoveEmptyEntries)){
                if(!Regex.IsMatch(item,@"\A[A-Za-z0-9_.]+/[A-Za-z0-9_.$]+\z"))
                    throw new SetupError("I couldn’t safely read the accessibility list. No services were changed.");
                if(item!=Service&&item!=Helper+"/"+Helper+".HomeRedirect")names.Add(item);
            }
        }
        if(enable)names.Add(Service);
        return string.Join(':',names);
    }

    Task<string> ReadServices()=>Shell("settings get secure "+Accessibility);
    async Task SetServices(string value)
    {
        if(value is "" or "null")await Shell("settings delete secure "+Accessibility);
        else await Shell("settings put secure "+Accessibility+" '"+value+"'");
    }
    static bool Same(string one,string two) => (one=="null"?"":one)==(two=="null"?"":two);
    async Task ChangeHome(bool enable)
    {
        string before=await ReadServices(), after=Services(before,enable);
        if(!enable && Same(before,after))return;
        string detached=Services(before,false);
        bool rebind=enable&&!Same(before,detached);
        string wasOn=await Shell("settings get secure accessibility_enabled");
        if(wasOn is not ("0" or "1" or "null"))
            throw new SetupError("Couldn’t check accessibility settings. No services were changed.");
        string wantOn=enable?"1":after.Length==0?"0":wasOn;
        // Compare immediately before writing. Preserve other entries, including
        // services whose Java class names contain a dollar sign.
        if(await ReadServices()!=before)
            throw new SetupError("Accessibility settings just changed. Please retry.");
        try {
            // A live Fire OS 7 binding can retain an older helper's capability list.
            // Rebind this service only, with a fresh read before each change.
            if(rebind){
                await SetServices(detached);
                await Task.Delay(800);
                if(!Same(await ReadServices(),detached))
                    throw new SetupError("Accessibility settings changed while updating the helper. Please retry.");
            }
            if(rebind||!Same(before,after))await SetServices(after);
            if(rebind||wantOn!=wasOn)await Shell("settings put secure accessibility_enabled "+wantOn);
            await Task.Delay(1300);
            if(!Same(await ReadServices(),after)||await Shell("settings get secure accessibility_enabled")!=wantOn)
                throw new SetupError("Fire OS declined the Home shortcut. See the manual guide.");
        } catch(SetupError){
            try {
                var live=await ReadServices();
                if(Same(live,after)||rebind&&Same(live,detached)) {
                    await SetServices(before);
                    if(rebind||wasOn!=wantOn && await Shell("settings get secure accessibility_enabled")==wantOn)
                        await Shell(wasOn=="null"?"settings delete secure accessibility_enabled":"settings put secure accessibility_enabled "+wasOn);
                }
            } catch(SetupError){throw new SetupError("The Home change could not be verified. Reconnect and choose Restore Home.");}
            throw;
        }
    }
    internal async Task<string> Restore()
    {
        report.Report("Removing the Simply TV shortcut from the Home button…");
        await ChangeHome(false);
        return "Home redirect is off. Press Home to return to Fire TV. Simply TV and its data are still installed.";
    }
    internal async Task<string> Install(bool shortcut)
    {
        using var payload=new Payload();
        report.Report("Installing and checking Simply TV…");
        payload.Extract();
        await InstallOne(payload,App,Payload.Main);
        if(shortcut){
            report.Report("Installing and checking the Home button helper…");
            await InstallOne(payload,Helper,Payload.Helper);
            report.Report("Enabling the Home button shortcut…");
            await ChangeHome(true);
        }
        await Shell("am start -W -n "+Launcher);
        if(!shortcut)return "Simply TV is installed. Home settings are unchanged. Press Menu, then choose Settings → Accounts & sign-in → Your services.";
        report.Report("Testing the Home button on the TV…");
        await Task.Delay(1100);
        await Shell("input keyevent 3");
        await Task.Delay(1050);
        for(int i=0;i<9;i++){
            var window=await Run(12,true,"-s",serial,"shell","dumpsys window windows | grep -m 1 mCurrentFocus");
            if(window.Contains(App+"/"))return "Home opened Simply TV. Hold Menu for quick settings. Turn off ADB debugging when ready.";
            await Task.Delay(700);
        }
        await Shell("am start -n "+Launcher);
        throw new SetupError("Simply TV is installed. Home didn’t return to it during the test. Check the Home guide for your Fire OS version.");
    }
}
