# Kia Stinger 2018 Gen5 내비 프로젝트

2018 Kia Stinger (CK) **표준형 5세대 내비게이션** (`LGE koecn`, Telechips TCC893X, Android 4.2.2 / API 17)를 위한 개인 프로젝트입니다.

- 순정 `upgrade.lgk` (TERJ / AES-128-CTR 컨테이너)의 검증 구조를 분석하고, **SYST 파티션만 최소 수정**한 개조 ROM을 빌드합니다.
- SD 카드 부팅 훅으로 ADB 스위치와 대시보드 앱 자동 설치/실행을 제어합니다.
- **대시보드 앱 소스·릴리스·문서는 [`apps/`](apps/)에 있습니다.** ROM/부팅 훅(`rom/`)과 앱(`apps/`)을 분리했습니다.

> ⚠️ Kia / Hyundai / LGE와 무관한 비공식 개인 프로젝트입니다.  
> 이 저장소에는 순정 펌웨어(`upgrade.lgk`), `.ver`, 지도 데이터, 추출된 순정 바이너리, 서명 키, 차량 로그가 **포함되지 않습니다.**

## 스크린샷

| 주행 | 타이어 · 배터리 |
|---|---|
| ![주행](docs/images/dashboard_main.jpg) | ![TPMS/배터리](docs/images/dashboard_tpms.jpg) |
| **에코** | **DPF** |
| ![에코](docs/images/dashboard_eco.jpg) | ![DPF](docs/images/dashboard_dpf.jpg) |

## 저장소 구성

```
.
├─ README.md / README_en.md
├─ INSTALL.md                설치 · SD 카드 · 업데이트 · 복구
├─ LICENSE                   MIT (개인 작성 코드/문서)
├─ NOTICE.md                 참고 프로젝트 및 고지
├─ SHA256SUMS / VALIDATION.json
├─ apps/                     대시보드 앱 소스 · 릴리스 APK · 앱 문서
│  ├─ README.md              앱 개요 · 기능 · 폴링 타임테이블 · 빌드/설치
│  ├─ dashboard.apk          릴리스 APK (v2.5, versionCode 16)
│  ├─ app/                   Android 앱 소스 (src, test, res, assets, pc/fake, build.ps1)
│  ├─ docs/                  CHANGELOG.md (변경 기록·OBD 요청표), VEHICLE_TEST.md (실차 로그 검증), DOUBLE_OBD.md (다른 OBD 진단기 공존)
│  └─ sd-card/               앱 로그 SD 복사용 stinger_log.sh, LOG_COPY
├─ rom/                      ROM 빌드 · SD 부팅 훅 · 검증 도구
│  ├─ README.md
│  └─ build/
│     ├─ build_rom_v1.py     개조 ROM V1 빌드 스크립트
│     ├─ changebootpart.sh   수정된 SYST 부팅 스크립트 (1412 B, 순정과 동일 크기)
│     ├─ stinger_hook.sh     SD 훅 v1 (ADB 스위치)
│     ├─ stinger_hook_v2.sh  SD 훅 v2 (ADB 스위치 + APK 자동 설치/실행)
│     ├─ FnvTool.java        FNV-1a 32bit 검증 도구
│     └─ MANIFEST_V1.json    V1 ROM 검증 값 (바이너리 미포함)
└─ docs/
   ├─ BUILD.md               ROM 구조 · 빌드 · 검증 절차
   ├─ ADB.md                 ADB 활성화/비활성화 · USB 모드 · 드라이버
   ├─ LIMITATIONS.md         제약 · 주의사항 · 면책
   ├─ RESEARCH.md            LGK 무결성/서명 검증 파이프라인 정적 분석 보고서
   ├─ BUILD_PLAN.md          빌드/검증 계획
   ├─ STATUS.md              진행 상태 기록
   └─ images/                실차 스크린샷
```

## 핵심 요약

### 1. ROM (SYST-only, V1)
- 수정 파일은 `/system/bin/changebootpart.sh` **1개 (1412 B, 순정과 동일 크기 in-place 교체)**.
  - 부팅 완료 시 `/storage/sdcard1/stinger_hook.sh`를 찾아 백그라운드로 실행
  - 훅이 없으면 순정 host/CarPlay 상태로 복원
  - 순정 자동모드 로직은 그대로 보존
- 그 외 변경: SYST SHA-256 trailer, TER FNV-1a 슬롯(`TER+0x7bd`), `.ver` 2행 CRC32.
- RECO / BOOT / BIMG / SNAP / SSNP / VTTS / MICO, 부팅 이미지/커널/복구/부트로더, 버전/지문은 **순정 그대로**.
- LGK 경로에는 RSA 서명 검증이 없고, FNV-1a(키 없음) + 파티션별 SHA-256 trailer + `.ver` CRC32만 존재합니다. RSA(`/res/keys`)는 별도의 OTA `update.zip` 경로에만 적용됩니다. 자세한 내용은 [`docs/RESEARCH.md`](docs/RESEARCH.md).

### 2. SD 부팅 훅
- **`ADB_ON` 있음** → USB device ADB 모드 (`usb_device`, `persist.sys.usb.config=mtp,adb`, `setusbmode device`)
- **`ADB_ON` 없음** → 순정 host/CarPlay 복원 (`iap2,ncm`, `setusbmode host`, `stop adbd`, `/data` 잔존 상태 정리)
- **훅 v2**: SD의 `dashboard.apk` MD5를 비교해 미설치/변경 시에만 `pm install -r`, 이후 앱 실행.
- 자세한 사용법은 [`INSTALL.md`](INSTALL.md), [`docs/ADB.md`](docs/ADB.md).

### 3. 대시보드 앱 (apps/)
- Android 4.2.2(API 17)용 네이티브 대시보드 앱 `com.stinger.dashboard`. v2.5(versionCode 16) 릴리스 APK 포함.
- 블루투스 ELM327(classic SPP)과 USB OBDLink EX(FTDI, Android 4.2.2 사용자 공간 USB-시리얼 드라이버)를 직접 읽습니다.
  - USB 권한 창이 없는 이 내비에서 루트 부팅 훅의 `UsbGrant`가 LGE `IUsbManager.getDeviceList(Bundle)`로 권한을 부여합니다.
- 표시 값 39개: RPM·속도·기어/락업·부스트(`010B` MAP − `0133` 대기압)·MAF(`0110`)·냉각수·미션오일·소모량/연비·DPF 잔량/온도/차압/재생 추정·TPMS 4바퀴·배터리·외기온 등.
- 주행/신호 로그 기록과 SD 자동 복사, 스팅어 엠블럼 플로팅 진입점 포함.
- 다른 OBD 진단기 공존(v2.2): 응답에 남의 프레임이 섞이면 능동 요청을 멈추고 ATMA로 엿들어(`ATCRA7EX` 필터, 10초 조용하면 능동 재시도) 같은 항목 값을 갱신합니다. 상세·실차 확인 항목은 [`apps/docs/DOUBLE_OBD.md`](apps/docs/DOUBLE_OBD.md).
- UI 강화(v2.3~v2.5): `신호 확인 → 연결`에서 켜면 RPM 오름/내림·고회전과 부스트·DPF 잔량 바·숫자, 에코 화면이 수치에 따라 색·끝 띠·잔상으로 강조됩니다(기본 꺼짐, 설정 저장). 디젤 기준(RPM 2200~3500·빨강 약 3000부터, DPF 12~18 g·재생 시도 16 g 선, 냉각수 85~95°C 정상).
- 자동 화면(v2.4/v2.5): 설정에서 켜고 10초 안에 다른 페이지로 이동하거나 10초가 지나면 주행→DPF→에코→타이어를 5초마다 순환합니다. 순환 중 페이지를 고르면 그 페이지로 가고 자동 화면이 꺼집니다. 화면 갱신은 4fps, 하단 탭은 5개(정비 페이지 삭제).
- 자세한 기능·요청 타임테이블·빌드/설치·실차 검증은 [`apps/README.md`](apps/README.md), [`apps/docs/VEHICLE_TEST.md`](apps/docs/VEHICLE_TEST.md).

### 4. 현재 검증 상태
- ROM V1: PC 왕복 복호화/재언팩 검증 완료, **실차 플래시 및 부팅 성공**  
  (차량 `/system/bin/changebootpart.sh` 해시가 빌드본과 일치 확인)
- SD 훅 v1/v2로 ADB 연결, `dashboard.apk` 설치·실행 확인
- 앱 v2.1: USB OBDLink EX 권한·연결·장시간 주행 로그 검증(`apps/docs/VEHICLE_TEST.md`), 재연결 백오프·연료 필터·DTE 꼬리값·부스트 눈금 조정
- 앱 v2.2: 다른 OBD 진단기 공존(응답 혼입 파서 보강·ATMA 엿듣기·10초 백오프) — PC 시험 완료(CoreTest 568 checks, 로그 재생 103 checks), 실차 ATMA 동작은 다음 주행에서 확인 필요
- 앱 v2.3: UI 강화 효과(설정에서 켜기/끄기, RPM·부스트·DPF 바와 숫자 강조) — CoreTest 589 checks, PC 렌더 확인, 실차 화면 확인 필요
- 앱 v2.4: 4fps 갱신·디젤 기준 강조·에코 강조·자동 화면 — CoreTest 659 checks, PC 렌더 확인, 실차 확인 필요
- 앱 v2.5: 자동 화면 시작 조건(설정 10초·이탈)·RPM 2200~3500 기준·정비 페이지 삭제 — CoreTest 656 checks, PC 렌더 확인, 실차 확인 필요
- ROM과 앱의 경계: ROM은 `rom/`(SYST 부팅 스크립트·검증 도구), 앱은 `apps/`(APK 소스·릴리스·앱 문서)
- 상세 수치: [`VALIDATION.json`](VALIDATION.json), [`rom/build/MANIFEST_V1.json`](rom/build/MANIFEST_V1.json)

## 호환성

- 대상: **2018 Kia Stinger (CK) 표준형 5세대 내비** (`CK.KOR.SOP.061.250114.STD_M`, LGE `koecn`, TCC893X, Android 4.2.2)
- 다른 차종/연식/내비(해외형, 4세대, 순정 옵션 차이 등)에는 사용하지 마세요.
- `upgrade.lgk`와 `.ver`는 저장소에 없으므로, 사용자가 직접 정식 경로로 받은 순정 패키지로 빌드해야 합니다.

## 설치

[`INSTALL.md`](INSTALL.md)를 참고하세요.

1. 순정 `upgrade.lgk` / `.ver` 백업
2. `rom/build/build_rom_v1.py`로 개조 ROM 빌드 및 PC 검증
3. SD 카드(루트)에 빌드한 `upgrade.lgk`, `Stinger_Navigation.ver`, `stinger_hook.sh`, [`apps/dashboard.apk`](apps/dashboard.apk) 배치
4. 차량 업데이트 메뉴에서 업데이트 실행 (동일 버전 경고 시 재설치 허용)
5. 부팅 후 SD 훅이 앱 설치/실행 및 ADB 스위치 처리

## 개발 · 빌드

**일반 사용자(Windows):** PowerShell 5.1과 본인 순정 `upgrade.lgk` + `Stinger_Navigation.ver`만 있으면 됩니다.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\rom\build\Build-Rom.ps1 `
  -StockLgk "D:\stock\upgrade.lgk" -StockVer "D:\stock\Stinger_Navigation.ver" -OutDir ".\Stinger_SD_build"
```

- 입력 순정 펌웨어(크기/SHA-256/`.ver`)를 검증하고, 내부에서 복호화·해시 계산 후 개조 ROM을 생성합니다.
- 기본 설정으로 테스트된 V1 ROM과 **바이트 단위 동일**하게 재현됩니다.
- 빌드/검증 절차: [`docs/BUILD.md`](docs/BUILD.md), [`docs/BUILD_PLAN.md`](docs/BUILD_PLAN.md)
- 정적 분석 보고서: [`docs/RESEARCH.md`](docs/RESEARCH.md)
- 빌드 스크립트: [`rom/build/`](rom/build/)

**대시보드 앱 빌드:** JDK 21과 `android-tools/`를 저장소 루트에 준비한 뒤
`powershell -NoProfile -ExecutionPolicy Bypass -File .\apps\app\build.ps1` → `apps/dashboard.apk` 생성.
자세한 내용은 [`apps/README.md`](apps/README.md).

## 안전 및 면책

- 개조 ROM 플래시는 **본인 책임**입니다. 반드시 순정 ROM을 백업하고, 시동/전원이 안정된 상태에서 SD를 분리하지 말고 진행하세요.
- 소프트웨어/하드웨어 변경으로 인한 손상, 데이터 손실, 보증 상실 등에 대해 작성자는 책임지지 않습니다.
- 자세한 제약은 [`docs/LIMITATIONS.md`](docs/LIMITATIONS.md).

## 참고 프로젝트

전체적인 저장소 구성과 문서 스타일은 아래 MIT 라이선스 프로젝트들을 참고했습니다. (각 프로젝트의 코드/저작물은 해당 라이선스를 따릅니다.)

- [reikop/veloster-n-dashboard](https://github.com/reikop/veloster-n-dashboard) — Veloster N JSN 헤드유닛용 대시보드/앱 런처 (MIT)
- [sung9155/i30-pd-dashboard](https://github.com/sung9155/i30-pd-dashboard) — i30 PD 대시보드 (MIT)

자세한 고지는 [`NOTICE.md`](NOTICE.md)를 참고하세요.

## 라이선스

이 저장소의 개인 작성 코드와 문서는 [MIT License](LICENSE)를 따릅니다.
