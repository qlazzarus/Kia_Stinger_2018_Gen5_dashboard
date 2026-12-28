// Self-contained ROM V1 builder for Kia Stinger 2018 Gen5 (LGE koecn, CK.KOR.SOP.061.250114.STD_M).
// Compiles with .NET Framework 4.x csc (PowerShell Add-Type). No external packages required.
using System;
using System.IO;
using System.Security.Cryptography;
using System.Text;

public static class StingerRomBuilder
{
    // Fixed for firmware CK.KOR.SOP.061.250114.STD_M
    public const long FILE_SIZE = 1206704697L;
    public const int TER_SIZE = 0x804;
    public const long BODY_SIZE = FILE_SIZE - TER_SIZE;          // 1206702645
    public const long SYST_START = 0x167008dL;
    public const long SYST_SIZE = 0x28500020L;                   // ext4 image + 0x20 SHA-256 trailer
    public const long SYST_IMG_SIZE = 0x28500000L;
    public const long SYST_TRAILER_OFF = SYST_START + SYST_IMG_SIZE; // 0x29b7008d
    public const long SCRIPT_OFF = 0xcb7c08dL;                   // /system/bin/changebootpart.sh data block
    public const int SCRIPT_LEN = 1412;
    public const int TER_SLOT_REL = 0x7bd;                       // 0x40a + (0x7e955953 % 1000)
    public const string STOCK_SHA256 = "95ca9a38d29487596d9f5a6be8774d0d624e0ac6db5c7d86fb50557add027e50";
    public const string STOCK_VER_LINE1 = "+|24165|CK.KOR.SOP.061.250114.STD_M|KM|Stinger_Navigation|336|1";
    public const string STOCK_VER_LINE2 = "Stinger_Navigation|upgrade.lgk|345947|1331723460|1206704697|1";

    // AES-128-CTR session key for this firmware's TER header (IV/counter starts at 0).
    static readonly byte[] AES_KEY = Hex("12596b205247371f072744367b1b361b");

    static byte[] Hex(string s)
    {
        byte[] b = new byte[s.Length / 2];
        for (int i = 0; i < b.Length; i++) b[i] = Convert.ToByte(s.Substring(i * 2, 2), 16);
        return b;
    }

    static string ToHex(byte[] b)
    {
        StringBuilder sb = new StringBuilder(b.Length * 2);
        foreach (byte x in b) sb.Append(x.ToString("x2"));
        return sb.ToString();
    }

    static string Sha256File(string path)
    {
        using (SHA256 sha = SHA256.Create())
        using (FileStream fs = File.OpenRead(path))
        {
            byte[] h = sha.ComputeHash(fs);
            return ToHex(h);
        }
    }

    // Generate AES-CTR keystream for the given file offset/length (big-endian 128-bit counter, initial 0).
    static byte[] Keystream(long fileOffset, int length)
    {
        long blockStart = fileOffset / 16;
        int skip = (int)(fileOffset % 16);
        int totalBlocks = (skip + length + 15) / 16;
        byte[] ctr = new byte[totalBlocks * 16];
        for (int i = 0; i < totalBlocks; i++)
        {
            ulong c = unchecked((ulong)blockStart + (ulong)i);
            int off = i * 16;
            // Counter block = little-endian counter value (bytes 0..7), rest zero.
            for (int j = 0; j < 8; j++)
                ctr[off + j] = (byte)(c >> (8 * j));
        }
        byte[] ks = new byte[totalBlocks * 16];
        using (Aes aes = Aes.Create())
        {
            aes.Mode = CipherMode.ECB;
            aes.Padding = PaddingMode.None;
            aes.Key = AES_KEY;
            using (ICryptoTransform enc = aes.CreateEncryptor())
            {
                int pos = 0;
                while (pos < ctr.Length)
                {
                    int n = Math.Min(1 << 20, ctr.Length - pos); // must be multiple of 16; 1MB is
                    enc.TransformBlock(ctr, pos, n, ks, pos);
                    pos += n;
                }
            }
        }
        byte[] res = new byte[length];
        Buffer.BlockCopy(ks, skip, res, 0, length);
        return res;
    }

    static byte[] XorAt(byte[] data, long fileOffset)
    {
        byte[] ks = Keystream(fileOffset, data.Length);
        byte[] outb = new byte[data.Length];
        for (int i = 0; i < data.Length; i++) outb[i] = (byte)(data[i] ^ ks[i]);
        return outb;
    }

    static uint Crc32File(string path)
    {
        uint[] table = new uint[256];
        for (uint i = 0; i < 256; i++)
        {
            uint c = i;
            for (int k = 0; k < 8; k++) c = ((c & 1) != 0) ? (0xEDB88320u ^ (c >> 1)) : (c >> 1);
            table[i] = c;
        }
        uint crc = 0xFFFFFFFFu;
        using (FileStream fs = File.OpenRead(path))
        {
            byte[] buf = new byte[1 << 20];
            int n;
            while ((n = fs.Read(buf, 0, buf.Length)) > 0)
                for (int i = 0; i < n; i++) crc = table[(crc ^ buf[i]) & 0xFF] ^ (crc >> 8);
        }
        return crc ^ 0xFFFFFFFFu;
    }

    static uint Fnv1aRange(string path, long length)
    {
        uint h = 2166136261u;
        using (FileStream fs = File.OpenRead(path))
        {
            byte[] buf = new byte[1 << 20];
            long left = length;
            while (left > 0)
            {
                int n = fs.Read(buf, 0, (int)Math.Min((long)buf.Length, left));
                if (n <= 0) throw new IOException("unexpected EOF in FNV");
                for (int i = 0; i < n; i++)
                {
                    h ^= buf[i];
                    h *= 16777619u;
                }
                left -= n;
            }
        }
        return h;
    }

    // Build new SYST SHA-256 trailer from stock ciphertext: decrypt SYST image, replace script bytes, hash.
    static byte[] ComputeNewSystTrailer(string stockLgk, byte[] newScript)
    {
        if (newScript.Length != SCRIPT_LEN) throw new Exception("changebootpart.sh must be exactly 1412 bytes");
        using (SHA256 sha = SHA256.Create())
        using (FileStream fs = File.OpenRead(stockLgk))
        {
            byte[] buf = new byte[1 << 20];
            long pos = SYST_START;
            long end = SYST_START + SYST_IMG_SIZE;
            while (pos < end)
            {
                int want = (int)Math.Min((long)buf.Length, end - pos);
                fs.Seek(pos, SeekOrigin.Begin);
                int got = 0;
                while (got < want)
                {
                    int n = fs.Read(buf, got, want - got);
                    if (n <= 0) throw new IOException("unexpected EOF");
                    got += n;
                }
                byte[] ks = Keystream(pos, want);
                for (int i = 0; i < want; i++) buf[i] = (byte)(buf[i] ^ ks[i]);
                // inject new script plaintext if this chunk overlaps the script region
                long cOff = pos;
                long cEnd = pos + want;
                long s0 = Math.Max(cOff, SCRIPT_OFF);
                long s1 = Math.Min(cEnd, SCRIPT_OFF + SCRIPT_LEN);
                if (s0 < s1)
                {
                    for (long p = s0; p < s1; p++)
                        buf[(int)(p - cOff)] = newScript[(int)(p - SCRIPT_OFF)];
                }
                sha.TransformBlock(buf, 0, want, null, 0);
                pos += want;
            }
            sha.TransformFinalBlock(new byte[0], 0, 0);
            return sha.Hash;
        }
    }

    static void CopyFile(string src, string dst)
    {
        using (FileStream fi = File.OpenRead(src))
        using (FileStream fo = File.Create(dst))
        {
            byte[] buf = new byte[4 << 20];
            int n;
            while ((n = fi.Read(buf, 0, buf.Length)) > 0) fo.Write(buf, 0, n);
        }
    }

    public static string Build(string stockLgk, string stockVer, string outDir, string changeBootPartPath, string hookPath, bool force)
    {
        if (!File.Exists(stockLgk)) throw new FileNotFoundException("stock upgrade.lgk not found", stockLgk);
        if (!File.Exists(stockVer)) throw new FileNotFoundException("stock Stinger_Navigation.ver not found", stockVer);
        if (!File.Exists(changeBootPartPath)) throw new FileNotFoundException("changebootpart.sh not found", changeBootPartPath);
        if (!File.Exists(hookPath)) throw new FileNotFoundException("stinger_hook.sh not found", hookPath);

        byte[] newScript = File.ReadAllBytes(changeBootPartPath);
        if (newScript.Length != SCRIPT_LEN)
            throw new Exception("changebootpart.sh must be exactly 1412 bytes (got " + newScript.Length + ")");

        // --- stock validation ---
        long len = new FileInfo(stockLgk).Length;
        if (len != FILE_SIZE)
            throw new Exception("Unexpected stock firmware size: " + len + " (expected " + FILE_SIZE + " for CK.KOR.SOP.061.250114.STD_M)");
        string sha = Sha256File(stockLgk);
        if (!force && !string.Equals(sha, STOCK_SHA256, StringComparison.OrdinalIgnoreCase))
            throw new Exception("Stock upgrade.lgk SHA-256 does not match the tested firmware CK.KOR.SOP.061.250114.STD_M.\n  got: " + sha + "\n  Use only the matching stock package, or pass -Force if you know what you are doing.");
        string[] verLines = File.ReadAllText(stockVer, Encoding.UTF8).Replace("\r\n", "\n").Split('\n');
        if (verLines.Length < 2 || !verLines[0].StartsWith("+|") || !verLines[1].StartsWith("Stinger_Navigation|upgrade.lgk|"))
            throw new Exception("Unexpected Stinger_Navigation.ver format");
        if (!force && (verLines[0] != STOCK_VER_LINE1 || verLines[1] != STOCK_VER_LINE2))
            throw new Exception("Stinger_Navigation.ver is not the stock CK.KOR.SOP.061.250114.STD_M manifest (or was already modified). Use a stock .ver or pass -Force.");

        // --- read TER header and check slot selector ---
        byte[] ter = new byte[TER_SIZE];
        using (FileStream fs = File.OpenRead(stockLgk))
        {
            fs.Seek(FILE_SIZE - TER_SIZE, SeekOrigin.Begin);
            int got = 0;
            while (got < TER_SIZE)
            {
                int n = fs.Read(ter, got, TER_SIZE - got);
                if (n <= 0) throw new IOException("EOF reading TER header");
                got += n;
            }
        }
        if (ter[0] != (byte)'T' || ter[1] != (byte)'E' || ter[2] != (byte)'R')
            throw new Exception("TER header not found");
        uint selector = BitConverter.ToUInt32(ter, 0x404);
        if ((int)(selector % 1000) != 947)
            throw new Exception("Unexpected TER selector (not this firmware): " + selector);
        uint oldHash = BitConverter.ToUInt32(ter, TER_SLOT_REL);
        // sanity: decrypt stock script region and trailer region
        byte[] oldScriptCipher = new byte[SCRIPT_LEN];
        using (FileStream fs = File.OpenRead(stockLgk))
        {
            fs.Seek(SCRIPT_OFF, SeekOrigin.Begin); fs.Read(oldScriptCipher, 0, SCRIPT_LEN);
        }
        byte[] oldScriptPlain = XorAt(oldScriptCipher, SCRIPT_OFF);
        string oldScriptSha = ToHex(SHA256.Create().ComputeHash(oldScriptPlain));
        // stock trailer ciphertext
        byte[] oldTrailerCipher = new byte[32];
        using (FileStream fs = File.OpenRead(stockLgk))
        {
            fs.Seek(SYST_TRAILER_OFF, SeekOrigin.Begin); fs.Read(oldTrailerCipher, 0, 32);
        }
        byte[] oldTrailerPlain = XorAt(oldTrailerCipher, SYST_TRAILER_OFF);

        // --- compute new SYST trailer ---
        Directory.CreateDirectory(outDir);
        string outLgk = Path.Combine(outDir, "upgrade.lgk");
        string outVer = Path.Combine(outDir, "Stinger_Navigation.ver");
        byte[] newTrailer = ComputeNewSystTrailer(stockLgk, newScript);

        // --- copy stock and patch ciphertext sections (CTR: cipher = plain XOR keystream) ---
        CopyFile(stockLgk, outLgk);
        using (FileStream fs = new FileStream(outLgk, FileMode.Open, FileAccess.ReadWrite))
        {
            // script
            byte[] ksScript = Keystream(SCRIPT_OFF, SCRIPT_LEN);
            byte[] scriptCipher = new byte[SCRIPT_LEN];
            for (int i = 0; i < SCRIPT_LEN; i++) scriptCipher[i] = (byte)(newScript[i] ^ ksScript[i]);
            fs.Seek(SCRIPT_OFF, SeekOrigin.Begin); fs.Write(scriptCipher, 0, SCRIPT_LEN);
            // trailer
            byte[] ksTr = Keystream(SYST_TRAILER_OFF, 32);
            byte[] trCipher = new byte[32];
            for (int i = 0; i < 32; i++) trCipher[i] = (byte)(newTrailer[i] ^ ksTr[i]);
            fs.Seek(SYST_TRAILER_OFF, SeekOrigin.Begin); fs.Write(trCipher, 0, 32);
        }

        // --- FNV-1a over new ciphertext body and patch TER+0x7bd ---
        uint fnv = Fnv1aRange(outLgk, BODY_SIZE);
        using (FileStream fs = new FileStream(outLgk, FileMode.Open, FileAccess.ReadWrite))
        {
            byte[] b = BitConverter.GetBytes(fnv);
            fs.Seek(FILE_SIZE - TER_SIZE + TER_SLOT_REL, SeekOrigin.Begin);
            fs.Write(b, 0, 4);
        }

        // --- CRC32 and .ver update ---
        uint crc = Crc32File(outLgk);
        int signedCrc = unchecked((int)crc);
        string[] fields = verLines[1].Split('|');
        if (fields.Length != 6 || fields[1] != "upgrade.lgk" || fields[4] != FILE_SIZE.ToString())
            throw new Exception("Unexpected .ver line 2");
        fields[3] = signedCrc.ToString();
        verLines[1] = string.Join("|", fields);
        File.WriteAllText(outVer, string.Join("\n", verLines), new UTF8Encoding(false));

        // --- copy SD hook ---
        File.Copy(hookPath, Path.Combine(outDir, "stinger_hook.sh"), true);

        // --- write build info ---
        string outSha = Sha256File(outLgk);
        string info =
            "stock_sha256=" + sha + "\n" +
            "upgrade.lgk_size=" + FILE_SIZE + "\n" +
            "upgrade.lgk_sha256=" + outSha + "\n" +
            "upgrade.lgk_crc32_unsigned=" + crc + "\n" +
            "upgrade.lgk_crc32_signed=" + signedCrc + "\n" +
            "ter_fnv1a=" + fnv.ToString("x8") + "\n" +
            "ter_slot_rel=0x" + TER_SLOT_REL.ToString("x") + "\n" +
            "syst_sha256_trailer=" + ToHex(newTrailer) + "\n" +
            "changebootpart_sha256=" + ToHex(SHA256.Create().ComputeHash(newScript)) + "\n" +
            "stinger_hook_sha256=" + Sha256File(hookPath) + "\n" +
            "stock_changebootpart_sha256=" + oldScriptSha + "\n" +
            "old_ter_fnv=0x" + oldHash.ToString("x8") + "\n";
        File.WriteAllText(Path.Combine(outDir, "BUILD_INFO.txt"), info, new UTF8Encoding(false));

        return info;
    }
}
