# Kia Stinger 2018 Gen5 (LGE koecn) Head Unit Project

Personal project for a 2018 Kia Stinger (CK) Standard 5th-generation head unit
(LGE `koecn`, Telechips TCC893X, Android 4.2.2 / API 17).

This repository contains **only personal source code, scripts, and documentation**.
It does **NOT** include any Kia/Hyundai firmware images (`upgrade.lgk`), `.ver`
manifests, map data, or extracted proprietary binaries.

## Repository layout

- [`rom/`](rom/) — ROM build scripts, SD boot hooks, integrity verification tools,
  and analysis/build documentation.
- `app/` — dashboard application (added separately).

## Notes

- The ROM itself is built locally from an officially obtained stock `upgrade.lgk`;
  build outputs are not committed here.
- Signing keys, credentials, vehicle logs, and proprietary payloads are intentionally
  excluded.
