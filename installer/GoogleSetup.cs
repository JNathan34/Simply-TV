using System.Buffers.Binary;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.RegularExpressions;

namespace SimplyTV;

internal sealed partial class Bridge
{
    internal static byte[] GoogleOptions(string? file,string search)
    {
        var values=new Dictionary<string,object>();
        if(!string.IsNullOrWhiteSpace(file)) {
            try {
                if(new FileInfo(file).Length>65536)
                    throw new SetupError("Choose the small JSON file for a TV OAuth client.");
                using var json=JsonDocument.Parse(File.ReadAllBytes(file));
                if(!json.RootElement.TryGetProperty("installed",out var client))
                    throw new SetupError("Choose the JSON from a TVs and Limited Input devices client.");
                string id=client.GetProperty("client_id").GetString()??"";
                string secret=client.GetProperty("client_secret").GetString()??"";
                if(!Regex.IsMatch(id,@"\A[0-9]{6,}-[A-Za-z0-9_-]{10,}\.apps\.googleusercontent\.com\z")||
                   !Regex.IsMatch(secret,@"\A[a-zA-Z0-9_-]{18,128}\z"))
                    throw new SetupError("The Google client file looks incomplete. Download its JSON again.");
                values["tv_client"]=new {client_id=id,client_secret=secret};
            } catch(Exception error) when (error is JsonException or KeyNotFoundException or InvalidOperationException){
                throw new SetupError("Choose the downloaded TV OAuth client JSON from Google Cloud.");
            }
        }
        if(!string.IsNullOrWhiteSpace(search)){
            if(!Regex.IsMatch(search.Trim(),@"\A[A-Za-z0-9_-]{32,120}\z"))
                throw new SetupError("Check the restricted API key, or leave that box empty.");
            values["search_key"]=search.Trim();
        }
        if(values.Count==0)throw new SetupError("Choose a TV client file or enter your own restricted YouTube key first.");
        return JsonSerializer.SerializeToUtf8Bytes(values);
    }

    static async Task Send(NetworkStream socket,string channel,byte[] clear,CancellationToken cancel)
    {
        var size=new byte[4];
        await socket.ReadExactlyAsync(size,cancel);
        int length=BinaryPrimitives.ReadInt32BigEndian(size);
        if(length is <128 or >2048)throw new SetupError("The TV didn’t provide a valid pairing key.");
        byte[] encoded=new byte[length];
        await socket.ReadExactlyAsync(encoded,cancel);
        using var rsa=RSA.Create();
        rsa.ImportSubjectPublicKeyInfo(encoded,out int read);
        if(read!=length||rsa.KeySize!=2048)throw new SetupError("Unexpected TV pairing key.");
        byte[] key=RandomNumberGenerator.GetBytes(32);
        try {
            byte[] wrapped=rsa.Encrypt(key,RSAEncryptionPadding.OaepSHA256);
            byte[] nonce=RandomNumberGenerator.GetBytes(12), ciphertext=new byte[clear.Length], tag=new byte[16];
            using(var aes=new AesGcm(key,tag.Length))
                aes.Encrypt(nonce,clear,ciphertext,tag,Encoding.ASCII.GetBytes(channel));
            BinaryPrimitives.WriteInt32BigEndian(size,ciphertext.Length+tag.Length);
            await socket.WriteAsync(wrapped,cancel);
            await socket.WriteAsync(nonce,cancel);
            await socket.WriteAsync(size,cancel);
            await socket.WriteAsync(ciphertext,cancel);
            await socket.WriteAsync(tag,cancel);
            var ack=new byte[1];
            await socket.ReadExactlyAsync(ack,cancel);
            if(ack[0]!=1)throw new SetupError("The TV did not confirm saving the Google settings.");
        } finally { CryptographicOperations.ZeroMemory(key); }
    }

    // Private, single-use connection. No Google credential appears in command
    // arguments, the setup log, or a file on the TV's shared storage.
    internal async Task<string> Configure(byte[] bytes)
    {
        try {
            report.Report("Checking the installed launcher…");
            await Verify(App,Payload.Main);
            string channel=Convert.ToHexStringLower(RandomNumberGenerator.GetBytes(16));
            string port=await Adb("forward","tcp:0","localabstract:pptv."+channel);
            if(!ushort.TryParse(port,out ushort number)||number==0)
                throw new SetupError("Couldn’t open the private connection. Reconnect the TV and retry.");
            try {
                report.Report("Sending your settings to this TV…");
                await Shell("am start -W -n "+Launcher+" --es profile_channel "+channel);
                await Task.Delay(480);
                using var deadline=new CancellationTokenSource(TimeSpan.FromSeconds(25));
                using var client=new TcpClient(AddressFamily.InterNetwork);
                await client.ConnectAsync(IPAddress.Loopback,number,deadline.Token);
                await Send(client.GetStream(),channel,bytes,deadline.Token);
                return "Saved on the TV. Choose Sign in with Google on the welcome screen or open your profile picture twice and select Add account. Scan the QR code with your phone.";
            } finally { await Run(8,true,"-s",serial,"forward","--remove","tcp:"+number); }
        } finally { CryptographicOperations.ZeroMemory(bytes); }
    }
}
