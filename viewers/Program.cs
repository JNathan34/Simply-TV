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
        string script=Bridge.HomeCommand(p.Second);
        if(p.RemoteHome||!script.Contains("= \"12\"")||script.Contains('\r')||
            !script.Contains("Vendor_0171_Product_0421.kl")||!script.Contains("echo OPEN")||
            !script.Contains("1 172")||!script.Contains("armeabi-v7a"))return 6;
        if(p.MainHome||!Bridge.HomeCommand(0).Contains("= \"0\""))return 7;
        foreach(int id in new[]{-1,1,9,30000}){
            try{Bridge.HomeCommand(id);return 7;}catch(InvalidDataException){}
        }
        string nonce=Guid.NewGuid().ToString("N");
        foreach(int from in new[]{0,12}){
            int to=p.Other(from);
            string command=Bridge.Handoff(p,from,nonce);
            if(!command.Contains($"am switch-user {to}")||!command.Contains($"am start --user {to} ")||
                !command.Contains("--es viewer_ticket "+nonce)||Bridge.Handoff(p,from,null).Contains("viewer_ticket"))return 11;
            foreach(bool choose in new[]{false,true}){
                string relay=Bridge.Relay(p,from,nonce,choose);
                string uri="content://uk.plexpoint.tvhome.viewers/"+(choose?"choice":"cards")+"/"+nonce;
                if(!relay.Contains($"content read --user {(choose?from:to)} --uri {uri} | content write --user {(choose?to:from)} --uri {uri} >/dev/null")||
                   relay.Contains($"/ready/{nonce}")!=choose)return 8;
            }
        }
        foreach(string value in new[]{nonce+"\n","x",nonce+";id",nonce[..30]+"XX"}){
            try{Bridge.Relay(p,0,value,true);return 9;}catch(InvalidDataException){}
            try{Bridge.Handoff(p,0,value);return 12;}catch(InvalidDataException){}
        }
        try{Bridge.Relay(p,8,nonce,true);return 10;}catch(InvalidDataException){}
        const string n="0123456789abcdef0123456789abcdef",tag="ffF9mBokxa-7ueU0EXFUy_7kok0ewA5df6chOJIY-O4";
        string[] local=Catalogue.Inventory(sample+"\norg.example.tv/.TV\norg.example.tv/.TV\norg.invalid/.TV",
            "package:org.example.tv  installer=com.amazon.venezia\npackage:org.invalid installer=null\n"+
            "package:org.not.available installer=com.amazon.venezia\npackage:com.fake.unknown installer=com.amazon.venezia.fake",
            "package:com.plexapp.android");
        if(!local.SequenceEqual(["air.ITVMobilePlayer","org.example.tv","uk.co.bbc.iplayer"])||
            Catalogue.Selection("LOCAL "+tag+" "+n,n,local)!="org.example.tv"||
            Catalogue.Selection("LOCAL "+tag+" "+nonce,nonce,local)!=null||
            Catalogue.Selection("LOCAL "+tag+" "+n,n,[])!=null||
            Catalogue.Selection("LOCAL org.example.tv "+n,n,local)!=null)return 13;
        string shelf=Bridge.Shelf(p,n,local);
        if(!shelf.Contains("content read --user 0")||!shelf.Contains("content write --user 12")||
            !shelf.Contains("/shelf/"+n+"/"+string.Join(",",local)+" | "))return 14;
        foreach(string item in new[]{"single","x.y/.","a.b;id","app.test\n","a.b,extra","-bad.has","a..b","x.ä"}){
            try{Bridge.Shelf(p,n,[item]);return 15;}catch(InvalidDataException){}
        }
        Console.WriteLine("Pairing, local profile exchange, fixed viewer targets, Remote Home and app catalogue passed.");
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
    readonly ToolStripMenuItem remote=new("Remote Home · second viewer");
    readonly ToolStripMenuItem primary=new("Remote Home · main viewer");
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
        void AddHome(ToolStripMenuItem item,bool isMain){
          string title=isMain?"main viewer":"second viewer";
          item.Checked=isMain?pairing.MainHome:pairing.RemoteHome;
          item.Click+=(_,_)=>{
            bool enable=!item.Checked;
            if(enable&&MessageBox.Show($"The Stick will filter the supported Fire TV remote’s buttons while the {title} is active. Only a short Home tap sends an open request to this PC. No keys are stored. Enable this shortcut?",
                "Simply TV Viewers",MessageBoxButtons.YesNo,MessageBoxIcon.Question,MessageBoxDefaultButton.Button2)!=DialogResult.Yes)return;
            try{
                pairing.SaveRemote(isMain,enable);
                item.Checked=enable;item.Text="Remote Home · "+title;
                if(next=="")Enqueue("refresh");
            }catch(Exception){
                MessageBox.Show("Check the saved TV pairing and try again.","Simply TV Viewers",MessageBoxButtons.OK,MessageBoxIcon.Warning);
            }
          };
          menu.Items.Add(item);
        }
        AddHome(primary,true);AddHome(remote,false);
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
                Bridge.Pick? change;
                ToolStripMenuItem currentRemote=id==0?primary:remote;
                string remoteLabel="Remote Home · "+(id==0?"main viewer":"second viewer");
                using(var c=new CancellationTokenSource()){
                    waiting=c;
                    Task listener=Task.CompletedTask;
                    try{
                        if(currentRemote.Checked){
                            currentRemote.Text=remoteLabel+" · waiting";
                            listener=bridge.ListenHome(id,active=>{
                                if(!c.IsCancellationRequested)currentRemote.Text=remoteLabel+(active?" · ready":" · waiting");
                            },c.Token);
                        }
                        change=await bridge.Wait(id,()=>{
                            Show(id==0?"Main viewer connected":"Second viewer connected");
                        },c.Token);
                    }finally{
                        c.Cancel();waiting=null;
                        await listener;
                        currentRemote.Text=remoteLabel;
                    }
                }
                if(change!=null&&next==""){
                    Show(id==0?"Opening second viewer…":"Returning to main viewer…");
                    await bridge.Switch(id,change);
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
