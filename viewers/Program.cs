using System.Security.Cryptography;
using System.Text;

namespace SimplyTV.Viewers;

internal static class Program
{
    const string Id=@"Local\SimplyTV.Viewers.1";
    internal const string Home=Id+".Home", MainViewer=Id+".MainViewer", Stop=Id+".Stop";
    [STAThread]
    static int Main(string[] args)
    {
        if(args is ["--self-test"])return Test();
        if(args.Length>0){
            string? name=args[0] switch{"--home"=>Home,"--return"=>MainViewer,"--stop"=>Stop,_=>null};
            if(name==null||args.Length!=1||!EventWaitHandle.TryOpenExisting(name,out var signal))return 2;
            using(signal)signal.Set();
            return 0;
        }
        using var mutex=new Mutex(true,Id,out bool first);
        if(!first)return 0;
        ApplicationConfiguration.Initialize();
        try{
            using var tray=new Viewers(Pairing.Load());
            Application.Run(tray);
            return 0;
        }catch{
            MessageBox.Show("Check the saved TV pairing and Android Platform Tools on this PC.",
                "Simply TV Viewers",MessageBoxButtons.OK,MessageBoxIcon.Information);
            return 1;
        }
    }
    static int Test()
    {
        var p=new Pairing("192.168.10.52",Convert.ToHexString(SHA256.HashData(Encoding.UTF8.GetBytes("sample"))),
            12,"SimplyTV-fab12e6789123456");
        string user="UserInfo{12:SimplyTV-fab12e6789123456:10}";
        if(!p.Matches("sample",user)||p.Matches("another",user)||p.Matches("sample",user.Replace("12:","120:"))
            ||p.Matches("sample",user.Replace("fab","cde"))||p.Other(12)!=0||p.Other(0)!=12||p.Role(0)!="main"
            ||p.Role(12)!="second"||(p with{Second=0}).Valid()||(p with{Label=p.Label+";"}).Valid())return 1;
        foreach(string ip in new[]{"8.8.8.8","127.0.0.1","192.168.1.2:5555","192.168.1.2\n","10.1.2.3/24","172.32.1.9"})
            if((p with{Address=ip}).Valid())return 2;
        try{p.Other(13);return 3;}catch(InvalidDataException){}
        const string sample="uk.co.bbc.iplayer/.Main\r\nair.ITVMobilePlayer/.Main\ncom.plexapp.android/.Main\n"+
            "com.fake.unknown/.Home\ncom.amazon.firetv.youtube.fake/.Main\ncom.spotify.tv.android;bad/.App";
        var offers=Catalogue.Offers(sample,"package:com.plexapp.android\r\npackage:uk.co.bbc.iplayer.extra");
        if(offers.Count!=2||Catalogue.Match("ADD bbc nonce","nonce",offers)!="uk.co.bbc.iplayer"||
            Catalogue.Match("ADD itvx nonce","nonce",offers)!="air.ITVMobilePlayer")return 4;
        foreach(string value in new[]{"ADD bbc other","ADD bbc nonce\r","ADD bbc nonce; id","ADD plex nonce",
            "ADD spotify nonce","ADD uk.co.bbc.iplayer nonce","ADD fake nonce","ADD youtube nonce","SWITCH nonce"})
            if(Catalogue.Match(value,"nonce",offers)!=null)return 5;
        Console.WriteLine("Pairing, local addresses, fixed viewer targets and the TV app allowlist passed.");
        return 0;
    }
}

internal sealed class Viewers:ApplicationContext
{
    readonly NotifyIcon icon;
    readonly ToolStripMenuItem status=new("Connecting…"){Enabled=false};
    readonly EventWaitHandle open=new(false,EventResetMode.AutoReset,Program.Home);
    readonly EventWaitHandle main=new(false,EventResetMode.AutoReset,Program.MainViewer);
    readonly EventWaitHandle stop=new(false,EventResetMode.AutoReset,Program.Stop);
    readonly Bridge bridge;
    readonly System.Windows.Forms.Timer signals=new(){Interval=600};
    CancellationTokenSource? waiting;
    string next="";
    bool exiting;

    internal Viewers(Pairing pairing)
    {
        bridge=new Bridge(pairing);
        var menu=new ContextMenuStrip();
        menu.Items.Add(status);menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Open Simply TV",null,(_,_)=>Enqueue("open"));
        menu.Items.Add("Return to main viewer",null,(_,_)=>Enqueue("main"));
        menu.Items.Add(new ToolStripSeparator());
        menu.Items.Add("Return to main and exit",null,(_,_)=>Enqueue("stop"));
        icon=new NotifyIcon{Icon=Icon.ExtractAssociatedIcon(Application.ExecutablePath)??SystemIcons.Application,
            Text="Simply TV Viewers",ContextMenuStrip=menu,Visible=true};
        icon.DoubleClick+=(_,_)=>Enqueue("open");
        signals.Tick+=(_,_)=>{
            if(stop.WaitOne(0))Enqueue("stop");
            if(main.WaitOne(0))Enqueue("main");
            if(open.WaitOne(0))Enqueue("open");
        };
        signals.Start();
        Application.Idle+=Start;
    }
    void Enqueue(string task)
    {
        if(exiting||next=="stop")return;
        next=task;waiting?.Cancel();
    }
    void Show(string value)
    {
        if(status.Text==value)return;
        status.Text=value;icon.Text="Simply TV Viewers · "+value;
        try{File.WriteAllText(Pairing.State,value);}catch(IOException){}
    }
    async void Start(object? sender,EventArgs e)
    {
        Application.Idle-=Start;
        while(!exiting){
            string action=next;next="";
            try{
                if(action=="stop"||action=="main"){
                    Show("Returning to main viewer…");
                    if(await bridge.Check()!=0||action=="main")await bridge.Return();
                    if(action=="stop"){exiting=true;break;}
                }
                int id=await bridge.Check();
                if(action=="open"){Show("Opening Simply TV…");await bridge.Open(id);}
                if(next!="")continue;
                bool change;
                using(var c=new CancellationTokenSource()){
                    waiting=c;
                    try{
                        change=await bridge.Wait(id,()=>{
                            Show(id==0?"Main viewer connected":"Second viewer connected");
                        },c.Token);
                    }finally{waiting=null;}
                }
                if(change&&next==""){
                    Show(id==0?"Opening second viewer…":"Returning to main viewer…");
                    await bridge.Switch(id);
                }
            }catch(OperationCanceledException)when(next!=""){continue;}
            catch(Exception err){
                if(action=="stop"){
                    Show("Could not confirm the main viewer");
                    icon.ShowBalloonTip(5000,"Simply TV Viewers",
                        "The TV is unavailable. Reopen the controller to return to the main viewer.",ToolTipIcon.Warning);
                    await Task.Delay(2000);
                    exiting=true;break;
                }
                Show(err is InvalidDataException?"Check the paired TV and user":"Waiting for the paired TV");
                using var retry=new CancellationTokenSource();
                waiting=retry;
                try{if(next=="")await Task.Delay(5000,retry.Token);}
                catch(OperationCanceledException){}
                finally{waiting=null;}
            }
        }
        Show("Stopped");
        ExitThread();
    }
    protected override void Dispose(bool disposing)
    {
        if(disposing){
            signals.Dispose();open.Dispose();main.Dispose();stop.Dispose();
            icon.Visible=false;icon.ContextMenuStrip?.Dispose();icon.Dispose();
        }
        base.Dispose(disposing);
    }
}
