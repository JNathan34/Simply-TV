using System.Runtime.InteropServices;
using System.Security.Cryptography;
using System.Security.Cryptography.X509Certificates;

namespace SimplyTV;

internal static class Publisher
{
    [StructLayout(LayoutKind.Sequential)]
    private struct FileInfoNative
    {
        internal uint size;
        internal IntPtr name, file, subject;
    }

    [StructLayout(LayoutKind.Sequential)]
    private struct TrustData
    {
        internal uint size;
        internal IntPtr policy, sip;
        internal uint ui, revocation, choice;
        internal IntPtr file;
        internal uint action;
        internal IntPtr state, url;
        internal uint flags, context;
        internal IntPtr settings;
    }

    [DllImport("wintrust.dll", ExactSpelling=true)]
    [DefaultDllImportSearchPaths(DllImportSearchPath.System32)]
    private static extern int WinVerifyTrust(IntPtr window, ref Guid action, ref TrustData data);

    // Validate the Authenticode signature before considering the publisher name.
    internal static bool IsGoogle(string path)
    {
        var action = new Guid("00AAC56B-CD44-11D0-8CC2-00C04FC295EE");
        var info = new FileInfoNative {
            size=(uint)Marshal.SizeOf<FileInfoNative>(), name=Marshal.StringToCoTaskMemUni(path)
        };
        var data = new TrustData {
            size=(uint)Marshal.SizeOf<TrustData>(), ui=2, choice=1,
            file=Marshal.AllocCoTaskMem((int)info.size)
        };
        try {
            Marshal.StructureToPtr(info,data.file,false);
            if (WinVerifyTrust(new IntPtr(-1),ref action,ref data)!=0) return false;
            // The loader introduced in .NET 9 accepts certificate files, not
            // Authenticode-signed executables. Constrain this call to verified PE files.
            if(X509Certificate2.GetCertContentType(path)!=X509ContentType.Authenticode)return false;
#pragma warning disable SYSLIB0057
            using var cert=X509Certificate.CreateFromSignedFile(path);
#pragma warning restore SYSLIB0057
            return cert.Subject.StartsWith("CN=Google LLC, O=Google LLC,", StringComparison.OrdinalIgnoreCase);
        } catch (CryptographicException) { return false; }
        finally {
            Marshal.FreeCoTaskMem(info.name);
            Marshal.FreeCoTaskMem(data.file);
        }
    }
}
