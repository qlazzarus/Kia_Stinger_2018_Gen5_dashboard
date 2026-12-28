import os, struct, hashlib, zlib, subprocess, shutil, time, json

STOCK_LGK = r"C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\upgrade.lgk"
STOCK_VER = r"C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\Stinger_Navigation.ver"
STOCK_DEC = r"C:\Users\sunwoo\AppData\Local\Temp\opencode\stinger\lgk_out\upgrade.lgk.decrypted"
BUILD = r"C:\Users\sunwoo\Documents\main_project\build"
OUT = r"C:\Users\sunwoo\Downloads\Stinger_SD_build_V1"
HOOK_SRC = os.path.join(BUILD, "stinger_hook.sh")
FnvTool_java = os.path.join(BUILD, "FnvTool.java")
JDK_BIN = r"C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot\bin"

FILE_SIZE = 1206704697
TER_SIZE = 0x804
BODY_SIZE = FILE_SIZE - TER_SIZE          # 1206702645
SYST_START = 0x167008d
SYST_SIZE = 0x28500020
SYST_IMG = SYST_SIZE - 0x20
SYST_TRAILER = SYST_START + SYST_IMG      # 0x3ec008d
SCRIPT_OFF = 0xcb7c08d                    # /bin/changebootpart.sh data block inside SYST
SCRIPT_LEN = 1412

def align_up(x, a=4):
    return (x + a - 1) & ~(a - 1)

def build_changebootpart():
    hook = (
        "(i=0;while [ ! -f /storage/sdcard1/stinger_hook.sh ] && [ $i -lt 30 ];"
        "do sleep 1;i=$((i+1));done;"
        "if [ -f /storage/sdcard1/stinger_hook.sh ];then "
        "/system/bin/sh /storage/sdcard1/stinger_hook.sh;"
        "else stop adbd;rm -f /data/ATSON /data/system/usb_mode.dat;"
        "setprop persist.sys.usb.config iap2,ncm;sleep 2;setusbmode host;fi) >/dev/null 2>&1 &"
    )
    orig = "\n".join([
        'BOOTP=originboot;INTENT="android.intent.action.MASTER_CLEAR";FASTBOOT_HIB_PROP=ro.fben.hibernated;GETPROP=/system/bin/getprop;FASTBOOT_HIBERNATED=`$GETPROP $FASTBOOT_HIB_PROP`;AUTOMODE_FLAG_FILE=/ivibackup/AUTO_MODE',
        'if [ $# -gt 0 ];then AUTO_ON=$1;if [ "$AUTO_ON" = "auto" ];then if [ -f $AUTOMODE_FLAG_FILE ];then AUTOMODE_FLAG=`cat ${AUTOMODE_FLAG_FILE}`;if [ -z "$FASTBOOT_HIBERNATED" ];then exit;elif [ -z "$AUTOMODE_FLAG" ];then echo "auto chanage boot partition";elif [ $FASTBOOT_HIBERNATED -ne 1 ];then echo "do not change boot partition [ HIBERNATED =  $FASTBOOT_HIBERNATED ] ";exit;elif [ "$AUTOMODE_FLAG" = "done" ];then exit;fi;else echo "there is no $AUTOMODE_FLAG_FILE";exit;fi;fi;fi',
        'cat /proc/mounts|grep system|grep p2',
        'if [ $? -eq 0 ];then BOOTP=safeboot;else BOOTP=originboot;fi',
        '/system/bin/am broadcast -a $INTENT --es purpose $BOOTP',
    ])
    body = "#!/system/bin/sh\n" + hook + "\n" + orig + "\n"
    raw = body.encode("ascii")
    if len(raw) > SCRIPT_LEN:
        raise SystemExit(f"changebootpart too long: {len(raw)} > {SCRIPT_LEN}")
    if len(raw) == SCRIPT_LEN:
        return raw
    rem = SCRIPT_LEN - len(raw)
    # pad with a comment line / spaces, staying shell-valid
    if rem >= 3:
        pad = b"\n#" + b" " * (rem - 3) + b"\n"
    elif rem == 2:
        pad = b"\n\n"
    elif rem == 1:
        pad = b"\n"
    else:
        pad = b""
    out = raw + pad
    assert len(out) == SCRIPT_LEN, (len(out), rem)
    return out

def sha256_range(f, start, end):
    h = hashlib.sha256()
    f.seek(start)
    left = end - start
    while left > 0:
        b = f.read(min(1 << 22, left))
        if not b:
            raise IOError("unexpected EOF")
        h.update(b)
        left -= len(b)
    return h.digest()

def run_fnv(path, length):
    cls = os.path.join(BUILD, "FnvTool.class")
    if not os.path.exists(cls):
        subprocess.run([os.path.join(JDK_BIN, "javac.exe"), "-d", BUILD, FnvTool_java], check=True)
    r = subprocess.run([os.path.join(JDK_BIN, "java.exe"), "-cp", BUILD, "FnvTool", path, str(length)],
                       check=True, capture_output=True, text=True)
    for line in r.stdout.splitlines():
        line = line.strip()
        if len(line) == 8:
            try:
                return int(line, 16)
            except ValueError:
                pass
    raise RuntimeError("FnvTool output parse failed: " + r.stdout + r.stderr)

def main():
    os.makedirs(OUT, exist_ok=True)
    t0 = time.time()
    new_script = build_changebootpart()
    with open(os.path.join(BUILD, "changebootpart.sh"), "wb") as f:
        f.write(new_script)
    print("new changebootpart.sh:", len(new_script), "sha256", hashlib.sha256(new_script).hexdigest())

    # stock script from extracted fs
    stock_script_path = r"C:\Users\sunwoo\AppData\Local\Temp\opencode\stinger\lgk_out\extracted\SYST_system_ext4\fs\bin\changebootpart.sh"
    stock_script = open(stock_script_path, "rb").read()
    assert len(stock_script) == SCRIPT_LEN

    sd = open(STOCK_DEC, "rb")
    sd.seek(SCRIPT_OFF)
    old_script = sd.read(SCRIPT_LEN)
    if old_script != stock_script:
        raise SystemExit("stock script mismatch at SCRIPT_OFF")
    sd.seek(SYST_TRAILER)
    old_trailer = sd.read(32)
    # sanity: stock trailer == sha256(stock SYST image)
    stock_digest = sha256_range(sd, SYST_START, SYST_START + SYST_IMG)
    if stock_digest != old_trailer:
        raise SystemExit("stock SYST trailer mismatch")

    # new trailer over new SYST ext4 image
    h = hashlib.sha256()
    sd.seek(SYST_START)
    left = SCRIPT_OFF - SYST_START
    while left > 0:
        b = sd.read(min(1 << 22, left)); h.update(b); left -= len(b)
    h.update(new_script)
    sd.seek(SCRIPT_OFF + SCRIPT_LEN)
    left = (SYST_START + SYST_IMG) - (SCRIPT_OFF + SCRIPT_LEN)
    while left > 0:
        b = sd.read(min(1 << 22, left)); h.update(b); left -= len(b)
    new_trailer = h.digest()
    print("old trailer:", old_trailer.hex())
    print("new trailer:", new_trailer.hex())

    out_lgk = os.path.join(OUT, "upgrade.lgk")
    print("copying stock LGK ->", out_lgk)
    shutil.copyfile(STOCK_LGK, out_lgk)
    with open(out_lgk, "r+b") as df:
        # sanity old ciphertext
        df.seek(SCRIPT_OFF); old_c = df.read(SCRIPT_LEN)
        new_c = bytes(a ^ b ^ c for a, b, c in zip(old_c, old_script, new_script))
        df.seek(SCRIPT_OFF); df.write(new_c)
        df.seek(SYST_TRAILER); old_c = df.read(32)
        new_c = bytes(a ^ b ^ c for a, b, c in zip(old_c, old_trailer, new_trailer))
        df.seek(SYST_TRAILER); df.write(new_c)

    fnv = run_fnv(out_lgk, BODY_SIZE)
    print("new FNV-1a:", hex(fnv))
    ter_start = FILE_SIZE - TER_SIZE
    with open(out_lgk, "r+b") as df:
        df.seek(ter_start); ter = bytearray(df.read(TER_SIZE))
        sel = struct.unpack_from("<I", ter, 0x404)[0]
        idx = sel % 1000
        slot_rel = 0x40a + idx
        old_slot = struct.unpack_from("<I", ter, slot_rel)[0]
        print("TER selector", hex(sel), "idx", idx, "slot rel", hex(slot_rel), "old slot", hex(old_slot))
        struct.pack_into("<I", ter, slot_rel, fnv)
        df.seek(ter_start); df.write(ter)

    # crc32 of output
    crc = 0
    with open(out_lgk, "rb") as f:
        while True:
            b = f.read(1 << 24)
            if not b: break
            crc = zlib.crc32(b, crc)
    signed = crc - (1 << 32) if crc >= (1 << 31) else crc
    print("CRC32 unsigned", crc, hex(crc), "signed", signed)
    sha = hashlib.sha256()
    with open(out_lgk, "rb") as f:
        while True:
            b = f.read(1 << 24)
            if not b: break
            sha.update(b)
    lgk_sha = sha.hexdigest()
    print("sha256", lgk_sha)

    # update .ver
    ver = open(STOCK_VER, "rb").read()
    lines = ver.split(b"\n")
    assert lines[1].startswith(b"Stinger_Navigation|upgrade.lgk|")
    fld = lines[1].split(b"|")
    assert len(fld) == 6 and fld[4] == str(FILE_SIZE).encode(), fld
    fld[3] = str(signed).encode()
    new_line = b"|".join(fld)
    if new_line == lines[1]:
        raise SystemExit("ver line unchanged?")
    lines[1] = new_line
    out_ver = os.path.join(OUT, "Stinger_Navigation.ver")
    open(out_ver, "wb").write(b"\n".join(lines))

    # copy hook
    shutil.copyfile(HOOK_SRC, os.path.join(OUT, "stinger_hook.sh"))
    # normalize hook to LF
    hp = os.path.join(OUT, "stinger_hook.sh")
    hb = open(hp, "rb").read().replace(b"\r\n", b"\n")
    open(hp, "wb").write(hb)

    manifest = {
        "upgrade.lgk_size": FILE_SIZE,
        "upgrade.lgk_sha256": lgk_sha,
        "upgrade.lgk_crc32_unsigned": crc,
        "upgrade.lgk_crc32_signed": signed,
        "ter_fnv1a": f"{fnv:08x}",
        "ter_selector": f"0x{sel:08x}",
        "ter_idx": idx,
        "ter_slot_rel": f"0x{slot_rel:x}",
        "syst_sha256_trailer": new_trailer.hex(),
        "changebootpart_sha256": hashlib.sha256(new_script).hexdigest(),
        "stinger_hook_sha256": hashlib.sha256(hb).hexdigest(),
        "stock_ver_line2": lines[1].decode(),
        "elapsed_sec": round(time.time() - t0, 1),
    }
    with open(os.path.join(OUT, "MANIFEST.json"), "w", encoding="utf-8") as f:
        json.dump(manifest, f, ensure_ascii=False, indent=2)
    print(json.dumps(manifest, ensure_ascii=False, indent=2))

if __name__ == "__main__":
    main()
