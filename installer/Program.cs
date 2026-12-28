using System.IO;
using System.IO.Compression;
using System.Text;
using System.Windows;
using System.Windows.Media;
using System.Windows.Media.Imaging;

namespace SimplyTV;
internal static class Program
{
    // No command line option accepts an API key, OAuth client or password.
    [STAThread]
    public static int Main(string[] args)
    {
        try {
            if(args.Length==0)return new Application().Run(new SetupWindow());
            if(args is ["--self-test"])return SmokeTest();
            if(args is ["--tools-test",string zip]){
                var temp=Directory.CreateTempSubdirectory("SimplyTV-Check-").FullName;
                try {
                    using var archive=ZipFile.OpenRead(zip);
                    AndroidTools.Unpack(archive,temp);
                    return AndroidTools.Trusted(temp)?0:4;
                } finally { Payload.Clean(temp,AndroidTools.Files); }
            }
            if(args is ["--snapshot",string directory])return Snapshot(directory);
            if(args.Length==2 && args[0] is "--verify" or "--probe" or "--install-with-home"){
                var tools=AndroidTools.Find()??throw new SetupError("Install the Android SDK Platform Tools first.");
                var tv=new Bridge(tools,args[1],new Progress<string>(Console.WriteLine));
                tv.Connect().GetAwaiter().GetResult();
                if(args[0]=="--install-with-home"){
                    Console.WriteLine(tv.Install(true).GetAwaiter().GetResult());
                } else {
                    tv.Verify(Bridge.App,Payload.Main).GetAwaiter().GetResult();
                    tv.Verify(Bridge.Helper,Payload.Helper).GetAwaiter().GetResult();
                    if(args[0]=="--probe")
                        tv.Configure(Encoding.ASCII.GetBytes("{\"probe\":true}")).GetAwaiter().GetResult();
                }
                return 0;
            }
            return 2;
        } catch(Exception e){
            if(args.Length==0)MessageBox.Show("Setup could not start. See the manual installation guide on GitHub.","Simply TV");
            else Console.Error.WriteLine(e is SetupError?e.Message:e.GetType().Name);
            return 1;
        }
    }

    private static int SmokeTest()
    {
        static void Check(bool value) {if(!value)throw new InvalidDataException();}
        static void Reject(Action call){try{call();}catch(SetupError){return;}throw new InvalidDataException();}
        foreach(string ip in new[]{"192.168.0.101","172.16.0.1","172.31.255.254","10.7.6.5"})
            Check(Bridge.Address(ip)==ip+":5555");
        foreach(string bad in new[]{"0.0.0.0","192.168.1","192.168.1.126:5555","172.15.0.1","172.32.0.1","127.0.0.1","::1","example.com","1.1.1.1","10.1.1.256","10.0.0.1 test"})
            Reject(()=>Bridge.Address(bad));
        const string peers="com.example/.Voice:org.example/org.example.Talk$Reader";
        Check(Bridge.Services("null",true)==Bridge.Service);
        Check(Bridge.Services(Bridge.Service,false)=="");
        Check(Bridge.Services(peers,false)==peers);
        Check(Bridge.Services(peers,true)==peers+":"+Bridge.Service);
        Check(Bridge.Services(Bridge.Services(peers,true),true)==peers+":"+Bridge.Service);
        Check(Bridge.Services(Bridge.Service+":"+peers,false)==peers);
        Check(Bridge.Services(Bridge.Helper+"/"+Bridge.Helper+".HomeRedirect",false)=="");
        Reject(()=>Bridge.Services("some/app; malformed",true));
        Reject(()=>Bridge.GoogleOptions(null,"bad"));
        Reject(()=>Bridge.GoogleOptions(null,""));
        using var payload=new Payload();
        payload.Extract();
        foreach(var name in Payload.Apks){
            using var apk=ZipFile.OpenRead(payload[name]);
            Check(apk.GetEntry("AndroidManifest.xml")!=null&&apk.GetEntry("classes.dex")!=null);
            Check(apk.Entries.Count(e=>e.FullName.StartsWith("assets/wallpapers/"))==(name==Payload.Main?8:0));
            Console.WriteLine($"{name} {Payload.Expected(name)}");
        }
        return 0;
    }

    private static int Snapshot(string directory)
    {
        if(!Directory.Exists(directory))return 2;
        var app=new Application();
        var page=new SetupWindow{Width=712,Height=766};
        var root=(FrameworkElement)page.Content;
        page.Content=null;
        var host=new System.Windows.Controls.ContentControl {
            Content=root,Resources=page.Resources,FontSize=page.FontSize,FontFamily=page.FontFamily,
            Foreground=page.Foreground,UseLayoutRounding=true,
            HorizontalContentAlignment=HorizontalAlignment.Stretch,VerticalContentAlignment=VerticalAlignment.Stretch
        };
        int index=0;
        foreach(var tab in new[]{page.InstallPage,page.GooglePage,page.RestorePage}){
            tab.IsChecked=true;
            var size=new Size(page.Width,page.Height);
            host.Measure(size);host.Arrange(new Rect(size));host.UpdateLayout();
            var preview=new RenderTargetBitmap((int)size.Width,(int)size.Height,96,96,PixelFormats.Pbgra32);
            preview.Render(host);
            var png=new PngBitmapEncoder();
            png.Frames.Add(BitmapFrame.Create(preview));
            using var output=File.Create(Path.Combine(directory,new[]{"setup.png","google-setup.png","restore-home.png"}[index++]));
            png.Save(output);
        }
        app.Shutdown();
        return 0;
    }
}
