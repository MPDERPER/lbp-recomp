# Test helper: a folder as a disc image (ISO9660 + Joliet), with Windows' own IMAPI.
#   powershell -File scripts/make_iso.ps1 FOLDER OUT.iso
param([Parameter(Mandatory)][string]$Folder, [Parameter(Mandatory)][string]$Out)
$ErrorActionPreference = 'Stop'
Add-Type -TypeDefinition @'
using System; using System.IO; using System.Runtime.InteropServices.ComTypes;
public static class IsoWriter {
    public static void Save(object source, string path) {
        var s = (IStream)source; var b = new byte[1 << 20]; STATSTG st; s.Stat(out st, 1);
        IntPtr got = System.Runtime.InteropServices.Marshal.AllocHGlobal(4);
        using (var f = File.Create(path))
            for (long left = st.cbSize; left > 0; ) {
                s.Read(b, (int)Math.Min(left, b.Length), got);
                int n = System.Runtime.InteropServices.Marshal.ReadInt32(got);
                if (n == 0) throw new EndOfStreamException();
                f.Write(b, 0, n); left -= n;
            }
        System.Runtime.InteropServices.Marshal.FreeHGlobal(got);
    }
}
'@
$fs = New-Object -ComObject IMAPI2FS.MsftFileSystemImage
$fs.FileSystemsToCreate = 3        # ISO9660 + Joliet
$fs.FreeMediaBlocks = 0            # no size limit
$fs.VolumeName = 'TEST'
$fs.Root.AddTree((Resolve-Path $Folder).Path, $false)
[IsoWriter]::Save($fs.CreateResultImage().ImageStream, $Out)
