# Stinger 2018 Gen5 ROM (SYST-only modification)

ROM modification and SD boot-hook tooling for the 2018 Kia Stinger head unit
(LGE `koecn`, TCC893X, Android 4.2.2, firmware `CK.KOR.SOP.061.250114.STD_M`).

> This folder does **not** contain any firmware image, `.ver` manifest, or map data.
> Build output (`upgrade.lgk`, `Stinger_Navigation.ver`) is generated locally from a
> stock package and must not be committed.

## Quick start (Windows, recommended)

Only **Windows PowerShell 5.1** (built into Windows 10/11) and your own stock
`upgrade.lgk` + `Stinger_Navigation.ver` are required. No Python, JDK, or external
decryption tool is needed: the builder decrypts/verifies the stock container internally
(AES-128-CTR, SHA-256, FNV-1a, CRC32).

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\rom\build\Build-Rom.ps1 `
  -StockLgk "D:\stock\upgrade.lgk" `
  -StockVer "D:\stock\Stinger_Navigation.ver" `
  -OutDir ".\Stinger_SD_build"
```

Outputs: `upgrade.lgk`, `Stinger_Navigation.ver`, `stinger_hook.sh`, `BUILD_INFO.txt`.
With the included `changebootpart.sh` / `stinger_hook_v2.sh`, this reproduces the tested
V1 ROM byte-for-byte (`SHA-256 384770f5…72347`).

- `-ChangeBootPart <path>` (optional; must be exactly 1412 bytes) and `-Hook <path>`
  (copied as `stinger_hook.sh`) allow advanced customization.
- The builder refuses non-matching stock firmware (size / SHA-256 / `.ver`) unless
  `-Force` is given. Use only `CK.KOR.SOP.061.250114.STD_M`.

## Contents

- `build/Build-Rom.ps1` + `build/RomBuilder.cs` — **self-contained Windows builder**
  (PowerShell 5.1 + inline C#). Builds from stock `upgrade.lgk` + `.ver` only.
- `build/changebootpart.sh` — modified `/system/bin/changebootpart.sh` (1412 B, same size
  as stock). Its only code change: at boot completion, in a background subshell, wait up
  to 30 s for `/storage/sdcard1/stinger_hook.sh` and run it via `/system/bin/sh`; if the
  hook is missing, restore stock host/CarPlay state. Original auto-mode logic is preserved.
- `build/stinger_hook.sh` — old SD hook v1 (historical; ADB_ON switch only, do not use).
- `build/stinger_hook_v2.sh` — final SD hook v2 (2026-12-29): no `ADB_ON`/USB ADB
  or USB OBD helper; starts `stinger_log.sh` if present, compares `dashboard.apk` MD5
  and installs/launches the app (success confirmed from `pm install` output `Success`),
  logs to `/data/local/stinger/hook.log`. This is the default hook copied to
  `stinger_hook.sh` by `Build-Rom.ps1`.
- `build/build_rom_v1.py` — original Python build script (developer/legacy; needs local
  paths, pre-decrypted plaintext and JDK for FNV). Prefer `Build-Rom.ps1` for general use.
- `build/FnvTool.java` — FNV-1a 32-bit helper used by the Python build script.
- `build/MANIFEST_V1.json` — checksums of the tested V1 ROM snapshot (binary not included).
- [`../docs/BUILD.md`](../docs/BUILD.md) — ROM format, build and verification procedure.
- [`../docs/BUILD_PLAN.md`](../docs/BUILD_PLAN.md) — build/verification/ADB/CarPlay plan.
- [`../docs/RESEARCH.md`](../docs/RESEARCH.md) — full static analysis of the LGK
  verification pipeline (AES-CTR container, FNV integrity, SHA-256 partition trailer,
  RSA only on the separate OTA `update.zip` path, etc.).

## What the ROM changes (V1)

Only the **SYST** partition is modified:

1. `/system/bin/changebootpart.sh` replaced in-place (1412 B, identical size, ext4
   metadata untouched).
2. SYST SHA-256 trailer (last 0x20 B of the SYST record) recomputed.
3. TER FNV-1a slot `TER+0x40a+(TER[0x404]%1000)` = `TER+0x7bd` updated to the new
   ciphertext-body FNV.
4. `Stinger_Navigation.ver` line 2 CRC32 updated.

All other partitions (RECO, BOOT, BIMG, SNAP, SSNP, VTTS, MICO), the main header
(version/fingerprint), partition offsets/sizes, and file size remain identical to stock.
No boot image, kernel, recovery, or bootloader change is made.

Reference values for the built V1 ROM are in `build/MANIFEST_V1.json` (build output is
not stored in this repository).

## SD card layout (verified on the actual unit)

`Navigation Updater` copies the contents of `NaU\Stinger_Navigation` **directly to the SD
root** (no `Stinger_Navigation` folder):

```
SD root (= /storage/sdcard1)
├─ upgrade.lgk               ← built ROM (replace stock)
├─ Stinger_Navigation.ver    ← rebuilt CRC32 (replace stock)
├─ stinger_hook.sh           ← final SD boot hook (v2)
├─ dashboard.apk             ← dashboard app (installed/launched by hook v2)
├─ stinger_log.sh / LOG_COPY ← (optional) SD log copy — see apps/sd-card/
├─ BIN/ DATA/ vr2_6/ swversion/   ← stock map data (untouched)
└─ HKMC_Navi_LCN.apk
```

Do **not** run the PC `Navigation Updater` "copy to SD" on a modified folder; its copy
stage verifies `.ver`/files against server INF metadata. Copy stock first, then replace
the two files directly on the SD card.

## Boot hook behavior (final v2)

- **No `ADB_ON`/USB device ADB support** and no USB OBD helper. Normal boot keeps stock
  host/CarPlay (`iap2,ncm`, `setusbmode host`). If leftover v1 `ADB_ON` state exists
  (`/data/ATSON`, `/data/system/usb_mode.dat`, non-host mode or running adbd), it is
  cleaned once at first boot.
- Removes old probe files from `/data/local/tmp` and starts `stinger_log.sh` if present
  on the SD root.
- Reads `/storage/sdcard1/dashboard.apk`, compares `busybox md5sum` with
  `/data/local/stinger/dashboard.md5`, runs `pm install -r` only when missing/changed
  (stores md5 only when `pm install` outputs `Success`), then starts
  `com.stinger.dashboard/.MainActivity` each boot (retries up to 4 times).
- Log: `/data/local/stinger/hook.log`.
- Step-by-step Navigation Updater → build → SD guide: [`../docs/NAV_UPDATER_GUIDE.md`](../docs/NAV_UPDATER_GUIDE.md) (Korean).

## Known limitations

- Built and verified on PC (round-trip decrypt/unpack, FNV, SYST trailer, `.ver` CRC32),
  and V1 was flashed on the test unit; always keep the stock ROM for recovery.
- Never flash while power is unstable; do not remove the SD card during update.
- `upgrade.lgk` itself contains no external RSA signature on the LGK path; RSA signature
  verification (`res/keys`) exists only for the separate OTA `update.zip` path.
