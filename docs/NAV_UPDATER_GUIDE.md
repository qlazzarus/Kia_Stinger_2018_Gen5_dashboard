# Navigation Updater로 순정 ROM 받기 → mod ROM 빌드 → SD 카드 설치 가이드

대상: **2018 Kia Stinger (CK) 표준형 5세대 내비게이션** (LGE `koecn`, TCC893X, Android 4.2.2)
대상 펌웨어: `CK.KOR.SOP.061.250114.STD_M`
대시보드 앱: v3.4.7 (versionCode 32)

> 이 문서의 경로는 GitHub 저장소 루트(`Kia_Stinger_2018_Gen5_dashboard`) 기준입니다.
> 순정 ROM·지도·빌드 산출물(`upgrade.lgk`, `Stinger_Navigation.ver`, `BUILD_INFO.txt` 등)은 용량이 크고 배포물이므로 저장소에 커밋하지 않습니다.

## 0. 한눈에 보기

1. **Navigation Updater**로 순정 ROM과 지도 데이터를 PC에 다운로드한다.
2. PC에서 `rom\build\Build-Rom.ps1`로 순정 ROM을 패치해 **mod ROM**(`upgrade.lgk`, `Stinger_Navigation.ver`)을 만든다.
3. SD 카드에 순정 데이터를 복사한 뒤, SD 카드 루트에서 **mod ROM 두 파일을 교체**하고 `stinger_hook.sh`, `dashboard.apk`(+ 선택 `stinger_log.sh`, `LOG_COPY`)를 복사한다.
4. SD 카드를 차량에 꽂고 내비 업데이트 메뉴에서 업데이트한다.

## 1. 준비물과 백업

- Windows PC (PowerShell 5.1 권장)
- **Navigation Updater** (Kia 내비 업데이트 프로그램)
- 2018 스팅어 표준형 5세대 내비용 SD 카드(지도 데이터가 있는 차량용 SD 카드, FAT32)
- 순정 `upgrade.lgk` + `Stinger_Navigation.ver` **원본 백업 2곳 이상**
  - 예: `C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation` 원본은 그대로 두고, 별도 폴더나 외장 디스크에 한 번 더 복사
- 이 저장소의 `rom\` 폴더 (빌드 스크립트)
- 최신 `dashboard.apk`: 저장소 `apps/dashboard.apk` 또는 릴리스 `v3.4.7`
  - v3.4.7 SHA-256: `6C0B496D1921B99C2A115BD324DCC2CFFA1545EE193CC9E03C9DE208AE130216`
- 최종 SD 훅 `stinger_hook.sh` (V2, 2026-12-29 최종본)
  - SHA-256: `68A610CE167F71CE46CF88DCC0A7C81142F166B2D44AFC3AECFB4BF998A70E64`
  - 빌드 출력에 포함되며, 저장소 `rom/build/stinger_hook_v2.sh`와 같다. **구버전 `stinger_hook.sh`(v1)는 사용하지 않는다.**

> 경고: 다른 펌웨어·다른 차량용 순정 ROM에는 적용하지 않는다. 빌드 스크립트는 대상 순정 ROM의 크기·SHA-256·`.ver`가 다르면 기본적으로 중단한다. `-Force`는 검증을 건너뛰므로 특별한 이유 없이 쓰지 않는다.

## 2. Navigation Updater로 PC에 순정 ROM 다운로드

1. PC에서 **Navigation Updater**를 실행한다.
2. **업데이트할 차종을 선택** 화면에서 왼쪽 차종 목록의 **스팅어**를 고르고, 오른쪽에서 **`스팅어 [표준형 5세대]`**를 선택한다.
   - 표시 정보: `표준형 5세대 내비게이션`, 배포일 `26년 9월`, 소프트웨어 버전 `CK.KOR.SOP.061.250114.STD_M`, 저장 방식 `SD카드`, 포맷 `FAT32`
   - **확인**을 누른다.

   ![Navigation Updater 차종 선택 화면 — 스팅어 [표준형 5세대]](images/nau_1_vehicle_select.png)

   *그림 1. 차종 선택 화면 — 왼쪽 목록에서 `스팅어`를 고르고 오른쪽에서 `스팅어 [표준형 5세대]`(`CK.KOR.SOP.061.250114.STD_M`)를 선택한다.*

3. **파일을 다운로드할 위치를 설정해주세요** 화면:
   - 최종 저장 위치: **하드디스크** (예: `하드디스크 [237.82 GB]`)
   - 임시 파일 저장 경로: `C:\Users\sunwoo\Downloads\NaU` (기본값, 변경 가능)
   - 필요한 용량: 약 **21GB** (데이터 용량 11GB). 다운로드·압축 해제 중 추가 공간이 필요하므로 하드디스크 여유 공간을 확인한다.
   - **확인**을 누르면 다운로드가 시작된다.

   ![Navigation Updater 다운로드 위치 설정 화면 — 하드디스크와 C:\Users\sunwoo\Downloads\NaU](images/nau_2_download_location.png)

   *그림 2. 다운로드 위치 설정 화면 — 최종 저장 위치 `하드디스크`, 임시 파일 저장 경로 `C:\Users\sunwoo\Downloads\NaU`.*

4. **파일 다운로드가 완료되었습니다** 화면이 나오면 완료된 것이다. 화면에는 다운로드 위치가 `C:\Users\sunwoo\Downloads\NaU`로 표시된다.

   ![Navigation Updater 다운로드 완료 화면 — SD 카드로 복사 버튼과 STEP 1·2](images/nau_3_download_done.png)

   *그림 3. 다운로드 완료 화면 — `SD 카드로 복사` 버튼이 보인다. 주의: 이 버튼은 **순정 폴더 상태에서만** 사용한다(2-1절).*

다운로드가 끝나면 실제 파일은 다음 폴더에 있다.

```text
C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\
  upgrade.lgk                 ← 순정 ROM (약 1.2GB, 1,206,704,697바이트)
  Stinger_Navigation.ver      ← 순정 버전/CRC 정보
  BIN\
  DATA\
  vr2_6\
  (그 외 순정 지도 파일)
```

- `C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\` **원본은 절대 수정하지 말고 그대로 둔다.** 나중에 순정 복구할 때 다시 쓴다.
- 순정 `upgrade.lgk`의 SHA-256은 `95CA9A38D29487596D9F5A6BE8774D0D624E0AC6DB5C7D86FB50557ADD027E50`이어야 한다.

### 2-1. 순정 상태에서 SD 카드로 복사 (선택)

SD 카드에 순정 지도·ROM을 채우는 방법은 두 가지다.

- **Navigation Updater 사용**: 완료 화면의 **`SD 카드로 복사`** 버튼을 눌러 안내에 따라 SD 카드에 복사한다.
- **탐색기 사용**: `NaU\Stinger_Navigation\` 폴더 **안의 내용물**을 SD 카드 **루트**에 직접 복사한다.

> **중요**: Navigation Updater의 복사 기능은 순정 다운로드 폴더를 서버 `.ver` 정보와 대조한다. **mod ROM으로 바꾼 폴더를 Navigation Updater에 다시 연결하거나 `SD 카드로 복사`를 실행하지 않는다.** 순정 복사가 끝난 뒤(또는 탐색기로 복사한 뒤) SD 카드에서 직접 두 파일을 교체한다.
>
> SD 카드 루트에 `Stinger_Navigation` 폴더를 만들지 않는다. 내용물(`BIN`, `DATA`, `vr2_6`, `swversion`, `HKMC_Navi_LCN.apk` 등)이 SD 카드 **루트에 바로** 와야 한다.

## 3. PC에서 mod ROM 빌드

PowerShell을 열고 저장소 루트(또는 `rom\build\Build-Rom.ps1`이 있는 위치)에서 실행한다. 순정 파일 경로는 본인 PC 경로에 맞게 바꾼다.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\rom\build\Build-Rom.ps1 `
  -StockLgk "C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\upgrade.lgk" `
  -StockVer "C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\Stinger_Navigation.ver" `
  -OutDir "C:\Users\sunwoo\Downloads\Stinger_SD_build"
```

- `-OutDir`은 순정 `NaU` 폴더와 **다른** 폴더로 지정한다(예: `C:\Users\sunwoo\Downloads\Stinger_SD_build`).
- 기본 옵션은 `changebootpart.sh`(1,412바이트)와 `stinger_hook_v2.sh`(최종 훅)를 사용한다. 별도로 `-Hook`, `-ChangeBootPart`를 지정할 수도 있다.
- 빌드가 끝나면 `=== BUILD OK ===`와 출력 파일 목록이 표시된다.

출력 파일:

```text
C:\Users\sunwoo\Downloads\Stinger_SD_build\
  upgrade.lgk               ← mod ROM
  Stinger_Navigation.ver    ← mod ROM용 버전/CRC
  stinger_hook.sh           ← SD 부팅 훅 (기본 V2 최종본)
  BUILD_INFO.txt            ← 빌드 기록(원본/출력 해시, 크기 등)
```

기본 V1 빌드의 확인값:

| 항목 | 값 |
|---|---|
| mod `upgrade.lgk` 크기 | `1,206,704,697`바이트 (순정과 동일) |
| mod `upgrade.lgk` SHA-256 | `384770F518AA20E1A92A74A4914B33648EAA98A4E4A65DF8C49CCE57E5872347` |
| `stinger_hook.sh` SHA-256 (기본 V2) | `68A610CE167F71CE46CF88DCC0A7C81142F166B2D44AFC3AECFB4BF998A70E64` |
| `Stinger_Navigation.ver` 두 번째 줄 | `Stinger_Navigation\|upgrade.lgk\|345947\|26572380\|1206704697\|1` |

빌드 후 PowerShell에서 직접 확인:

```powershell
Get-FileHash .\upgrade.lgk -Algorithm SHA256
Get-FileHash .\stinger_hook.sh -Algorithm SHA256
Get-Content .\Stinger_Navigation.ver | Select-Object -First 3
Get-Content .\BUILD_INFO.txt
```

- SHA-256은 빌드 환경/버전에 따라 달라질 수 있으므로 **`BUILD_INFO.txt` 값과 방금 만든 파일 해시를 기준으로 확인**한다. 위 표는 기본 V1 설정으로 재현했을 때의 기준값이다.
- 빌드 산출물(`upgrade.lgk`, `Stinger_Navigation.ver`, `BUILD_INFO.txt`)은 저장소에 커밋하지 않는다.

## 4. SD 카드에 mod ROM · sh · apk 넣기

SD 카드를 PC에 연결하고 SD 카드 **루트**를 연다.

### 4-1. SD 카드에 순정 지도/ROM 넣기

아직 순정 데이터가 없다면 2-1절대로 SD 카드 루트에 순정 폴더 내용물을 복사한다.

### 4-2. mod ROM 두 파일로 교체

빌드 출력 폴더의 파일을 SD 카드 **루트**에 같은 이름으로 덮어쓴다.

- `Stinger_SD_build\upgrade.lgk` → `SD:\upgrade.lgk`
- `Stinger_SD_build\Stinger_Navigation.ver` → `SD:\Stinger_Navigation.ver`

### 4-3. `stinger_hook.sh` 복사

빌드 출력의 `Stinger_SD_build\stinger_hook.sh`를 SD 카드 루트에 복사한다.

- 기본 빌드에는 최종 V2 훅이 들어 있다.
- 저장소의 `rom/build/stinger_hook_v2.sh`를 직접 쓸 경우 SD 카드 루트에 `stinger_hook.sh`라는 이름으로 복사한다.
- 이 파일은 부팅 때 `changebootpart.sh`가 `/storage/sdcard1/stinger_hook.sh`로 실행한다. **줄 바꿈은 LF**여야 하며 메모장에서 편집하지 않는다.
- 빌드 출력(`Stinger_SD_build\stinger_hook.sh`)과 저장소 `rom/build/stinger_hook_v2.sh`의 내용이 같으면 어느 쪽을 복사해도 된다. 다만 저장소에서 직접 복사할 때는 파일 이름을 반드시 `stinger_hook.sh`로 바꾼다(이름이 `stinger_hook_v2.sh`인 채면 `changebootpart.sh`가 찾지 못한다).
- 이 파일이 없으면 `changebootpart.sh`가 순정 host/CarPlay 상태로 되돌린다. 즉 앱 자동 설치·실행과 로그 기록도 꺼진다.

### 4-4. `dashboard.apk` 복사

- 저장소 `apps/dashboard.apk` (릴리스 `v3.4.7`, SHA-256 `6C0B496D1921B99C2A115BD324DCC2CFFA1545EE193CC9E03C9DE208AE130216`)을 SD 카드 루트에 `dashboard.apk`라는 이름으로 복사한다.
- 파일 이름은 반드시 `dashboard.apk`여야 한다. 훅이 이 파일의 MD5를 비교해 새 버전이거나 설치돼 있지 않을 때만 `pm install -r`로 설치하고, 부팅 후 앱을 실행한다.
- 앱을 바꾸고 싶으면 `dashboard.apk`만 새 파일로 바꿔 SD 카드에 다시 넣으면 된다(훅 재빌드는 필요 없음).

### 4-5. SD 로그 기록을 켜려면 (선택)

주행 로그를 SD 카드로 복사하려면 다음 두 파일을 SD 카드 루트에 둔다.

- `apps/sd-card/stinger_log.sh` → `SD:\stinger_log.sh`
- 빈 파일 `LOG_COPY` → `SD:\LOG_COPY` (내용 없이 0바이트)

- `LOG_COPY`가 있으면 훅이 부팅 후 `stinger_log.sh`를 실행하고, 2분마다 새 로그만 `SD:\StingerDash\YYYY-MM\drive_*.csv`와 `SD:\StingerDash\log\`(`sig_*.csv`, `hook.log`, `copy.log`)로 복사한다.
- 녹음을 멈추려면 `LOG_COPY`를 삭제한다.
- 로그 기록은 선택 사항이며, 대시보드 앱 설치·실행에는 필요 없다.

### 4-6. 최종 SD 카드 구조 확인

```text
SD 카드 루트 (\ = /storage/sdcard1)
├─ upgrade.lgk                 ← mod ROM (빌드 출력)
├─ Stinger_Navigation.ver      ← mod ROM용 (빌드 출력, CRC32 갱신됨)
├─ stinger_hook.sh             ← 최종 V2 훅
├─ dashboard.apk               ← v3.4.7
├─ stinger_log.sh              ← (선택)
├─ LOG_COPY                    ← (선택, 빈 파일)
├─ BIN\                        ← 순정 지도 데이터 (그대로)
├─ DATA\                       ← 순정 지도 데이터 (그대로)
├─ vr2_6\                      ← 순정 지도 데이터 (그대로)
├─ swversion\                  ← 순정 지도 데이터 (그대로, 있는 경우)
└─ HKMC_Navi_LCN.apk           ← 순정 파일 (그대로)
```

- **`ADB_ON` 파일은 만들지 않는다.** 최종 V2 훅(2026-12-29)은 `ADB_ON`/USB device ADB 기능과 USB OBD helper를 제거했다. 평소처럼 순정 host/CarPlay 상태를 유지하며, 예전 V1 훅이 남긴 `/data/ATSON`·`/data/system/usb_mode.dat`가 있으면 첫 부팅 때 한 번만 정리한다.
- SD 카드의 지도 폴더(`BIN`, `DATA`, `vr2_6`, `swversion`)는 건드리지 않는다.
- Navigation Updater가 켜져 있으면 종료하고, SD 카드를 안전하게 제거한다.

## 5. 차량에서 업데이트

1. 차량 시동을 걸거나 ACC 상태에서 배터리 전압을 충분히 유지한다(업데이트 중 전원이 끊기지 않게 한다).
2. SD 카드를 차량 내비 SD 슬롯에 꽂는다.
3. 내비 화면에서 **전체 메뉴 → 업데이트** 메뉴로 들어가 업데이트를 실행한다.
4. 같은 버전이라는 안내가 나오면 **재설치/계속**을 선택한다.
5. 업데이트 중에는 **절대 전원을 끄거나 SD 카드를 빼지 않는다.** 진행 표시를 확인하고 자동 재부팅될 때까지 기다린다.

업데이트가 끝나고 재부팅되면 `changebootpart.sh`가 SD 카드의 `stinger_hook.sh`를 실행한다. 훅이 `dashboard.apk`를 설치/업데이트하고 대시보드 앱을 실행한다.

## 6. 업데이트 후 확인

- 부팅 후 카플레이/순정 host 동작이 정상인가
- 내비 업데이트 버전이 정상인가
- 대시보드 앱(`com.stinger.dashboard`)이 설치되어 있고, 재부팅 후에도 자동 실행되는가
- 필요하면 훅 로그 확인: `/data/local/stinger/hook.log` (ADB 또는 로그를 통해 확인)
- 훅 동작 확인용 명령(ADB 가능할 때):
  - `getprop persist.sys.usb.config` → `iap2,ncm`
  - `/data/ATSON`, `/data/system/usb_mode.dat` 없음
- SD 로그를 켰다면 `SD:\StingerDash\`에 `drive_*.csv`/`log\sig_*.csv`가 생기는가

## 7. 문제가 생기면 / 순정 복구

1. 차량 전원은 켠 상태로 둔다(업데이트 중 전원 차단 금지).
2. SD 카드를 PC에 연결하고 SD 루트의 `upgrade.lgk`와 `Stinger_Navigation.ver`를 **처음 백업해 둔 순정 파일**로 되돌린다.
3. SD 카드 루트에 예전 `ADB_ON`이 있으면 삭제한다(최종 훅은 `ADB_ON`을 만들지 않으며, 남아 있으면 첫 부팅 때 정리한다).
4. SD 카드를 차량에 꽂고 5절과 같은 방법으로 업데이트를 다시 실행한다.
5. 그래도 문제가 있으면 전원을 유지한 채 화면 상태를 확인하고, 순정 ROM으로 다시 시도한다.

- 순정 복구용 `NaU\Stinger_Navigation\` 원본 폴더는 절대 지우지 않는다.
- 이 빌드 방식은 LGK 업데이트 경로를 쓰며, 별도 OTA `update.zip`용 RSA 서명과는 무관하다. 대상 펌웨어가 정확히 `CK.KOR.SOP.061.250114.STD_M`일 때만 사용한다.

## 8. 참고 문서

- [INSTALL.md](../INSTALL.md) — 설치·SD 카드 레이아웃·복구 요약
- [rom/README.md](../rom/README.md) — ROM 패치 내용과 빌드 옵션
- [BUILD.md](BUILD.md) — ROM 빌드·검증 상세
- [apps/sd-card/README.md](../apps/sd-card/README.md) — SD 로그 기록·`LOG_COPY` 설명
- [apps/docs/SNIFF_PIDS.md](../apps/docs/SNIFF_PIDS.md) — 대시보드 표시 항목/PID 정리
- `rom/build/Build-Rom.ps1`, `rom/build/stinger_hook_v2.sh`, `apps/sd-card/stinger_log.sh`
