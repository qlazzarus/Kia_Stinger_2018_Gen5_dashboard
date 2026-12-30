# ADB 가이드

> **레거시 (v1 훅 전용):** 최종 SD 훅(2026-12-29, v2)은 ADB_ON/USB device ADB 기능과 USB OBD helper를 제거했습니다. 아래 내용은 과거 v1 훅 기록이며 현재 설치에는 적용되지 않습니다. 현재 설치는 항상 순정 host/CarPlay 상태이며 [`INSTALL.md`](../INSTALL.md)와 [`NAV_UPDATER_GUIDE.md`](NAV_UPDATER_GUIDE.md)를 참고하세요.

대상: 2018 Kia Stinger 표준형 5세대 내비 (LGE `koecn`, Android 4.2.2, `ro.debuggable=1`,
`ro.adb.secure` 미설정, USB ADB ID `18D1:4E42`)

## 활성화 / 비활성화

SD 루트(= `/storage/sdcard1`)의 **`ADB_ON`** 파일 유무로 결정됩니다.

| `ADB_ON` | 부팅 후 상태 | CarPlay |
|---|---|---|
| 없음 | 순정 host 모드 (`iap2,ncm`, `setusbmode host`) | 정상 |
| 있음 | USB device ADB 모드 (`mtp,adb`, `setusbmode device`) | 꺼짐 (노트북 직결용) |

- 플래그 변경 후 **재부팅**해야 적용됩니다.
- `stinger_hook.sh`가 부팅 완료 시 1차 적용 후 8초 뒤 한 번 더 확인합니다
  (`H.aO()`/`default-adb` 등과의 타이밍 경쟁 대비).

## 노트북 연결

1. SD 루트에 빈 `ADB_ON` 생성 → 차량 재부팅
2. 노트북을 차량 USB 포트에 연결
3. `adb devices -l` → `0123456789ABCDEF  device product:koecn model:TCC893X_EVM device:koecn`

```bash
adb devices -l
adb root                 # 지원되는 환경에서 root adbd 재시작
adb shell id
adb shell getprop sys.usb.mode        # usb_device
adb shell getprop persist.sys.usb.config  # mtp,adb
adb install -r dashboard.apk
adb shell am start -n com.stinger.dashboard/.MainActivity
```

- `ro.adb.secure`가 없으므로 인증 팝업은 뜨지 않습니다.
- 이 기기에서는 `adb root` 후에도 shell uid(2000)로 남는 경우가 있었습니다. 일반 설치는
  shell 권한으로도 `adb install`이 동작합니다. 로그(`/data/local/stinger/hook.log`)는 훅이
  디렉터리 755/로그 644로 조정하므로 adb shell에서 읽을 수 있습니다.

## Windows 드라이버

장치 관리자에서 아래 장치가 보여야 합니다.

- `USB\VID_18D1&PID_4E42` — USB Composite Device
- `USB\VID_18D1&PID_4E42&MI_00` — MTP
- `USB\VID_18D1&PID_4E42&MI_01` — Android Composite ADB Interface (class FF/42/01)

드라이버가 안 잡히면:
- Google USB Driver의 ADB 항목에 `PID_4E42`를 추가하거나
- Zadig로 ADB 인터페이스(`MI_01`)에 WinUSB를 설치
- `adb kill-server` 후 `adb devices -l` 재확인
- Windows에서 `adb`가 PATH에 없어도, 다른 앱(3uTools, Software Fix 등)에 번들된
  `adb.exe`를 전체 경로로 실행해 확인할 수 있습니다.

## 파일 전송 / 설치 예

```powershell
adb install -r "C:\...\dashboard.apk"
adb push dashboard.apk /data/local/tmp/dashboard.apk
adb shell pm install -r /data/local/tmp/dashboard.apk
```

## TCP ADB (참고)

차량 모듈/환경에 따라 `ncm0`(CarPlay NCM) 또는 `eth0`(192.168.0.2) 위 TCP 5555 경로를
시도할 수 있으나, 일반적인 사용은 위 USB device ADB 경로를 권장합니다.
관련 배경은 [`../rom/README.md`](../rom/README.md) 및 [`RESEARCH.md`](RESEARCH.md) 참고.

## 주의

- `ADB_ON`이 켜진 동안에는 USB가 device 모드라 CarPlay/무선 CarPlay 동글이 동작하지 않습니다.
- 개발이 끝나면 SD에서 `ADB_ON`을 삭제하고 재부팅하세요.
- `adb root`가 안 되더라도 `adb install`, `adb shell`(uid 2000), `adb pull/push`는 가능합니다.
