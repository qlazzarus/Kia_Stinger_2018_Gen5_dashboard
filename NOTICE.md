# NOTICE

## Reference projects

This repository's layout and documentation style were inspired by the following
MIT-licensed projects:

- **reikop/veloster-n-dashboard** — https://github.com/reikop/veloster-n-dashboard — MIT License
- **sung9155/i30-pd-dashboard** — https://github.com/sung9155/i30-pd-dashboard — MIT License

No source code from these projects is included in the current `rom/` tooling. If future
app code or assets are derived from them, their MIT copyright and permission notices
must be retained in the relevant files and in this NOTICE.

## Dashboard app (`apps/`)

- The app code in `apps/app/` is original work for this project (MIT), with signal-formula
  ideas from the MIT-licensed projects above. Their notices are retained in
  `apps/app/assets/NOTICE.txt`.
- Some Kia Stinger 2.2 diesel DID/UDS definitions and verification were cross-checked against
  **OBDb/Kia-Stinger** (https://github.com/OBDb/Kia-Stinger), licensed CC BY-SA 4.0.
  The app does not bundle OBDb's database; referenced definitions are noted in `apps/docs/`.
- Prebuilt release APK `apps/dashboard.apk` is signed with a project-specific key. The signing
  key and password are not included in this repository.

## Proprietary content

This repository does **not** include, and must not be used to redistribute:

- Kia / Hyundai / LGE stock firmware images (`upgrade.lgk`, partition images, recovery,
  bootloader, kernel, `SYST`/`BIN`/`DATA`/`vr2_6` payloads)
- `Stinger_Navigation.ver` manifests or map data
- Extracted proprietary binaries, ODEX/APK files, signing keys, or certificates

The build scripts operate locally on a stock firmware package obtained through official
channels by the vehicle owner. Any firmware image or map data remains subject to its
original terms and copyright.

## Trademarks

Kia, Stinger, Hyundai, LGE, and other product names are trademarks of their respective
owners. This is an unofficial personal project and is not affiliated with or endorsed by
them.
