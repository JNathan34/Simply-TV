using System.ComponentModel;
using System.Diagnostics;
using System.IO;
using System.Security.Cryptography;
using System.Windows;
using System.Windows.Controls;
using System.Windows.Media;
using Microsoft.Win32;

namespace SimplyTV;

public partial class SetupWindow : Window
{
    private const string Docs = "https://github.com/JNathan34/Simply-TV/blob/main/docs/";
    private string? clientPath;
    private bool running;
    internal SetupWindow()
    {
        InitializeComponent();
        ReleaseLabel.Text="Fire TV setup    ·    "+typeof(SetupWindow).Assembly.GetName().Version!.ToString(3);
        Height=Math.Min(SystemParameters.WorkArea.Height-20,766);
        Width=Math.Min(SystemParameters.WorkArea.Width-18,Width);
        InstallPage.IsChecked=true;
        Loaded+=(_,_)=>Ip.Focus();
    }
    void SelectPage(object sender,RoutedEventArgs e)
    {
        bool install=InstallPage.IsChecked==true, google=GooglePage.IsChecked==true;
        Steps.Visibility=HelperOption.Visibility=install?Visibility.Visible:Visibility.Collapsed;
        GoogleInfo.Visibility=Credentials.Visibility=google?Visibility.Visible:Visibility.Collapsed;
        RestoreInfo.Visibility=!install&&!google?Visibility.Visible:Visibility.Collapsed;
        Submit.Content=install?"Install Simply TV":google?"Send to TV":"Restore Amazon Home";
        Heading.Text=install?"Get your Fire TV ready":google?"Connect your own Google services":"Bring back Amazon Home";
        if(!google){Key.Clear();ClearFile(sender,e);}
        Message(install?"For Android-based Fire OS 7 and later. No factory reset.":google?"Use the same version of Setup that installed your TV app.":"You can turn this shortcut on again from Install.");
    }
    private static void Open(string url){
        if(url!=Docs+"INSTALL.md"&&url!=Docs+"GOOGLE.md"&&url!=AndroidTools.Terms)return;
        try { Process.Start(new ProcessStartInfo(url){UseShellExecute=true}); }
        catch(Win32Exception){MessageBox.Show(url,"Open this page in your browser");}
    }
    void Guide(object sender,RoutedEventArgs e)=>Open(Docs+"INSTALL.md");
    void SdkTerms(object sender,RoutedEventArgs e)=>Open(AndroidTools.Terms);
    void GoogleHelp(object sender,RoutedEventArgs e)=>Open(Docs+"GOOGLE.md");
    void AddressChanged(object sender,TextChangedEventArgs e) => Hint.Visibility=Ip.Text.Length==0?Visibility.Visible:Visibility.Hidden;
    void ClearFile(object sender,RoutedEventArgs e) {
        FileState.Text="No file chosen";
        ClearClient.Visibility=Visibility.Collapsed;
        clientPath=null;
    }
    void ChooseFile(object sender,RoutedEventArgs e)
    {
        var picker=new OpenFileDialog{
            Title="Select the Google TV client download",Filter="Google TV client (*.json)|*.json",AddToRecent=false
        };
        if(picker.ShowDialog(this)!=true)return;
        clientPath=picker.FileName;
        FileState.Text="TV client selected";
        ClearClient.Visibility=Visibility.Visible;
    }
    void Message(string text,bool error=false,bool success=false){
        Status.Text=text;
        Status.Foreground=error?new SolidColorBrush(Color.FromRgb(255,181,159)):
            success?new SolidColorBrush(Color.FromRgb(139,240,202)):(Brush)FindResource("Secondary");
    }
    protected override void OnClosing(CancelEventArgs e){
        if(running){e.Cancel=true;Message("Please keep Setup open until this step finishes.");}
        base.OnClosing(e);
    }
    async void Proceed(object sender,RoutedEventArgs e)
    {
        if(running)return;
        string ip=Ip.Text.Trim();
        bool install=InstallPage.IsChecked==true,google=GooglePage.IsChecked==true,shortcut=Shortcut.IsChecked==true;
        byte[]? options=null;
        try {
            _=Bridge.Address(ip);
            if(google) options=Bridge.GoogleOptions(clientPath,Key.Password);
            running=true;
            Options.IsEnabled=Submit.IsEnabled=false;Progress.Visibility=Visibility.Visible;
            Status.BringIntoView();
            var progress=new Progress<string>(s=>{if(running)Message(s);});
            Message("Checking Android tools…");
            var tool=await Task.Run(AndroidTools.Find);
            if(tool==null){
                if(MessageBox.Show(this,"Simply TV needs Android Platform Tools to connect to your TV. Setup can download them from Google and verify the publisher. Read the Android SDK terms using the link below before accepting.\n\nDo you accept Google’s Android SDK terms and want to download the tools?",
                    "Get Android Platform Tools",MessageBoxButton.YesNo,MessageBoxImage.Question,MessageBoxResult.No)!=MessageBoxResult.Yes){
                    Message("Nothing was installed. You can review the Android SDK terms below.");
                    return;
                }
                tool=await Task.Run(()=>AndroidTools.Fetch(progress));
            }
            string result=await Task.Run(async ()=>{
                var tv=new Bridge(tool,ip,progress);
                await tv.Connect();
                if(install)return await tv.Install(shortcut);
                if(google)return await tv.Configure(options!);
                return await tv.Restore();
            });
            if(google){Key.Clear();ClearFile(sender,e);}
            Message(result,success:true);
        } catch(SetupError problem) {
            Message(problem.Message,true);
        } catch(UnauthorizedAccessException) {
            Message("Windows couldn’t access a required file. Close any other copy of Setup and retry.",true);
        } catch(Exception) {
            Message("Setup couldn’t finish. Check the TV connection and your files, then try again. The setup guide has manual steps.",true);
        } finally {
            if(options!=null)CryptographicOperations.ZeroMemory(options);
            running=false;Options.IsEnabled=Submit.IsEnabled=true;Progress.Visibility=Visibility.Collapsed;
            Status.BringIntoView();
        }
    }
}
