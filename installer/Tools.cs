using System.Diagnostics;
using System.IO;
using System.IO.Compression;
using System.Net.Http;
using System.Reflection;
using System.Security.Cryptography;

namespace SimplyTV;

internal sealed class SetupError(string reason) : Exception(reason);

internal static class AndroidTools
{
    internal const string Terms = "https://developer.android.com/studio/terms";
    internal const string Official = "https://developer.android.com/tools/releases/platform-tools";
    private const string Download = "https://dl.google.com/android/repository/platform-tools-latest-windows.zip";
    private static readonly string Local = Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData);
    private static readonly string Cache = Path.Combine(Local, "Simply TV", "platform-tools");
    internal static readonly string[] Files = ["adb.exe", "AdbWinApi.dll", "AdbWinUsbApi.dll"];

    internal static bool Trusted(string directory)
    {
        if (!Path.IsPathFullyQualified(directory) || new Uri(directory).IsUnc) return false;
        return Files.All(name => {
            string file = Path.Combine(directory,name);
            return File.Exists(file) && Publisher.IsGoogle(file);
        });
    }
    internal static string? Find()
    {
        var sdk = Environment.GetEnvironmentVariable("ANDROID_HOME");
        var candidates = new List<string> { Cache, Path.Combine(Local,"Android","Sdk","platform-tools") };
        if (!string.IsNullOrWhiteSpace(sdk) && Path.IsPathFullyQualified(sdk))
            candidates.Add(Path.Combine(sdk,"platform-tools"));
        foreach (var path in candidates.Distinct(StringComparer.OrdinalIgnoreCase))
            if (Trusted(path)) return Path.Combine(path,Files[0]);
        return null;
    }

    internal static async Task<string> Fetch(IProgress<string> report)
    {
        report.Report("Getting Android Platform Tools from Google…");
        using HttpClient http = new() { Timeout = TimeSpan.FromMinutes(3), MaxResponseContentBufferSize = 64*1024*1024 };
        using var response = await http.GetAsync(Download);
        if (!response.IsSuccessStatusCode || response.RequestMessage?.RequestUri?.Scheme != "https")
            throw new SetupError("Google’s Android tools were unavailable. Try again or use the manual guide.");
        using var archive = new ZipArchive(await response.Content.ReadAsStreamAsync(),ZipArchiveMode.Read);
        string temp = Directory.CreateTempSubdirectory("SimplyTV-SDK-").FullName;
        try {
            report.Report("Verifying Google’s Android tools…");
            Unpack(archive,temp);
            Directory.CreateDirectory(Cache);
            foreach (var name in Files)
                File.Copy(Path.Combine(temp,name),Path.Combine(Cache,name),true);
            if (!Trusted(Cache)) throw new SetupError("The local tools could not be verified. See the manual guide.");
            return Path.Combine(Cache,Files[0]);
        }
        finally { Payload.Clean(temp,Files); }
    }

    internal static void Unpack(ZipArchive zip,string destination)
    {
        foreach (var name in Files) {
            var e=zip.GetEntry("platform-tools/"+name);
            if (e == null || e.Length is < 1024 or > 32*1024*1024) throw new SetupError("Unexpected Android tools archive.");
            e.ExtractToFile(Path.Combine(destination,name));
        }
        if (!Trusted(destination)) throw new SetupError("The download could not be verified as Google software. See the manual guide.");
    }
}

internal sealed class Payload : IDisposable
{
    internal const string Main="Simply-TV.apk", Helper="Simply-TV-Home-Button.apk";
    internal static readonly string[] Apks=[Main,Helper];
    private readonly string directory=Directory.CreateTempSubdirectory("SimplyTV-").FullName;
    public string this[string name] => Path.Combine(directory,name);

    internal static string Digest(string path) {
        using var input=File.OpenRead(path);
        return Convert.ToHexString(SHA256.HashData(input));
    }
    internal static string Expected(string name) {
        using var input=Assembly.GetExecutingAssembly().GetManifestResourceStream(name) ?? throw new SetupError("Missing application package.");
        return Convert.ToHexString(SHA256.HashData(input));
    }
    internal void Extract() {
        foreach (var name in Apks) {
            using var input=Assembly.GetExecutingAssembly().GetManifestResourceStream(name) ?? throw new SetupError("Missing application package.");
            using (var target=new FileStream(this[name],FileMode.CreateNew,FileAccess.Write,FileShare.None))
                input.CopyTo(target);
            if (Digest(this[name])!=Expected(name)) throw new SetupError("Couldn’t prepare the APK. Download Simply TV Setup again.");
        }
    }
    internal static void Clean(string dir,IEnumerable<string> names) {
        try {
            foreach (var name in names) File.Delete(Path.Combine(dir,name));
            Directory.Delete(dir,false);
        } catch (IOException) {} catch (UnauthorizedAccessException) {}
    }
    public void Dispose() => Clean(directory,Apks);
}
