# Stinger SD 통합 ROM 빌드 계획

- 작성일: 2026-12-27
- 근거: `STINGER_STATUS.md`, `stinger_upgrade_lgk_analysis_report.md`, `stinger-dashboard/INSTALLER_PLAN.md`, `stinger-dashboard/UI_PLAN.md`, 기존 빌드 폴더/분석 산출물
- 상태: **계획 단계** (아직 빌드/플래시하지 않음)

---

## 1. 진척 상황 파악

### 1.1 목표/확정 사항 (`STINGER_STATUS.md`)
- 목표: 2018 Kia Stinger(LGE koecn, Android 4.2.2, TCC893x)에 대시보드 앱(`dashboard.apk`)을 올려 RPM·수온 등 표시.
- 역할: 이 세션 = 펌웨어/설치, 다른 세션 = 앱/UI.
- 확정:
  - **플래시 없이 ADB 켜는 경로 없음** → `/system` 개조 ROM 플래시가 유일.
  - SD는 상시 삽입, 경로 `/storage/sdcard1` (지도 데이터 포함). 펌웨어 업데이트도 항상 SD로 진행.
  - 설치 방식: **SD 통합형** — SD 카드에 개조 ROM + `dashboard.apk`를 함께 두고, 부팅 훅이 `/storage/sdcard1`의 APK를 자동 설치.
  - 일반 자체서명 APK 가능(플랫폼 키 불필요). 런처에는 아이콘이 안 생기므로 앱이 자체 플로팅 버튼 필요.
  - 차량 데이터 경로(MICOM→EMS 전달 여부)는 아직 미검증(앱 세션 영역).
- 남은 작업(문서 기준):
  1. SD 루트 플래그 파일로 개발용 ADB ON/OFF, 플래그 없으면 순정 상태(CarPlay 정상)로 복귀.
  2. `dashboard.apk` 자동 설치/갱신(변경 시만) + 첫 설치 후 1회 실행.
  3. 앱 세션과 패키지 이름 확정(첫 실행에 필요).
  4. 실차 첫 플래시 검증(최대 불확실성). ADB 스위치만으로도 검증 가능.
- `STINGER_STATUS.md` §8: 최종 카드 빌드 응답이 안전 시스템으로 중단되어 빌드 보류 상태.

### 1.2 디스크에서 확인한 추가 산출물 (문서 작성 이후 포함)
| 폴더 | 내용 | 평가 |
|---|---|---|
| `C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\upgrade.lgk` | 순정 원본 | **복구용, 절대 수정 금지** |
| `C:\Users\sunwoo\Downloads\Stinger_ADB_build_USB\` | `/system/bin/changebootpart.sh`에 부팅 시 무조건 `usb_device`+ADB 블록 추가 | ADB는 되지만 **매 부팅 device 고정 → CarPlay 불가**, `/data` 잔존 상태로 순정 복귀 후에도 CarPlay 꺼짐(문서상 결함). **플래시 비권장** |
| `C:\Users\sunwoo\Downloads\Stinger_ADB_build\` | BIMG(부팅 이미지 램디스크)에 `carplay-adb.sh`+`init.koecn.rc` 트리거 추가, ncm0 192.168.0.2 + TCP ADB | Plan A. 부팅 이미지 수정이라 secure boot 불확실성 있음. 시스템 전용 빌드로 대체됨 |
| `C:\Users\sunwoo\Downloads\Stinger_ADB_build_SYST\` | `changebootpart.sh`(1412 B 동일 크기)만 수정. 부팅 완료 후 ncm0에 IP 없을 때만 192.168.0.2/24 할당 + `service.adb.tcp.port=5555` + adbd 재기동. CarPlay/USB 설정 무수정 | **시스템 전용(벽돌 안전) 최신 빌드**. PC 검증(FNV·SYST trailer·CRC32) 완료. 단 ①무조건 ADB ON(플래그 없음) ②APK 자동 설치 없음 ③TCP ADB 실제 도달 경로 미검증 |
| `C:\Users\sunwoo\Documents\main_project\stinger-dashboard\` | `dashboard.apk` 측 문서(`INSTALLER_PLAN.md`, `UI_PLAN.md`, 목업). **APK/패키지명은 아직 미확정** | 앱 세션 결과 대기 |

> 요약: 기존 최신 `Stinger_ADB_build_SYST`가 “시스템 전용 + `changebootpart.sh` 훅”의 안전한 기반을 이미 PC 검증까지 마쳤습니다. 여기에 **SD 플래그 스위치 + 순정 복귀(cleanup) + APK 자동 설치**를 얹는 것이 최단 경로입니다.

---

## 2. 최종 설계 (권장안)

### 2.1 핵심 아이디어: “ROM은 얇은 런처, 로직은 SD에”
1. **ROM 수정은 `/system/bin/changebootpart.sh` 1개 파일만** (기존 SYST 빌드와 동일, 1412 B 동일 크기 in-place 교체).
   - 순정 `init.rc`가 `on property:sys.boot_completed=1 → start changebootpart`로 root 실행.
   - **중요:** 순정 스크립트는 `/ivibackup/AUTO_MODE`가 없으면 중간에 `exit`하므로, 추가 블록은 **파일 맨 앞**에 둔다(기존 빌드도 맨 앞에 추가).
   - 추가 블록은 백그라운드 서브셸로:
     - `/storage/sdcard1/stinger_hook.sh`가 나타날 때까지 최대 N초 대기(부팅 직후 SD 마운트 레이스 대비)
     - 있으면 `/system/bin/sh /storage/sdcard1/stinger_hook.sh` 실행
     - 없으면(SD 제거/파일 없음) **인라인 순정 복구**: `stop adbd; rm -f /data/ATSON /data/system/usb_mode.dat; setprop persist.sys.usb.config iap2,ncm; sleep 2; setusbmode host`
   - 그 아래에 순정 `changebootpart.sh` 원래 로직을 (공백/주석만 압축해) 그대로 보존 → 전체 1412 B 유지.
2. **실제 로직(ADB 스위치, APK 설치)은 SD 카드의 `/storage/sdcard1/stinger_hook.sh`에 둔다.**
   - 장점: 앱 패키지명/설치 로직/ADB 모드가 바뀌어도 **재플래시 불필요**(SD 파일만 교체). ROM 빌드는 이 스텁을 넣는 1회성.
   - 단점/주의: vfat이므로 **LF 줄바꿈, ASCII/POSIX sh**로 작성. `/system/bin/sh script`로 호출하므로 noexec 영향 없음. SD가 물리적으로 접근 가능한 사람은 root 스크립트를 넣을 수 있음(개인 차량 전제).
3. 다른 파티션(BIMG/BOOT/RECO/SNAP/SSNP/VTTS/MICO), 커널, 부트로더는 **절대 수정하지 않음** → secure boot/벽돌 위험 최소화. `SYST`만 수정.

### 2.2 ADB 스위치 사양
- 플래그 파일: **`/storage/sdcard1/ADB_ON`** (빈 파일).
  - **있음 → 개발용 USB ADB ON**: 무선 CarPlay 동글을 뽑고 노트북을 USB로 연결해 사용하는 모드.
    ```
    echo usb_device > /data/system/usb_mode.dat; sync
    setprop persist.sys.usb.config mtp,adb; sleep 2; setusbmode device
    ```
    (기존 USB 빌드와 동일한 공장 `setDeviceMode` 경로. 예상 USB ID `18D1:4E42`, `ro.adb.secure` 미설정 → 인증 팝업 없음)
  - **없음 → 순정 복귀 / CarPlay 정상**: 매 부팅 명시적으로 정리(잔존 상태 방지):
    ```
    stop adbd
    rm -f /data/ATSON /data/system/usb_mode.dat
    setprop persist.sys.usb.config iap2,ncm
    sleep 2
    setusbmode host
    ```
    (`default-adb.sh`와 동일 효과 + 확실한 `setusbmode host` 호출 + ATSON 제거). `/data/ATSON`은 순정에 없는 파일이므로 제거가 순정 상태.
  - **플래그 변경은 재부팅 후 적용**(부팅 훅 1회 실행). 토글 테스트: ON 부팅 → ADB 확인 → OFF 부팅 → CarPlay 복귀 확인.
  - 선택(2차): 플래그 파일 내용이 `tcp`이면 CarPlay(host) 유지 + `ncm0=192.168.0.2/24`, `service.adb.tcp.port=5555`, adbd 재기동(기존 SYST 빌드 로직). TCP 도달 경로가 실차에서 확인되면 유용하지만, 기본은 확실한 USB device 모드로.
- 레이스 대응: `changebootpart.sh`는 `sys.boot_completed=1`에 실행됨. `H.aO()`(EngineerService)가 부팅 중 `default-adb`를 실행할 수 있으므로:
  - 플래그 ON分支은 `setusbmode device`를 **5초 후 1차, 15초 후 2차 재확인**(이미 device면 `setusbmode`가 no-op인지 실기기에서 확인; 문자열상 "Already changed..." 존재).
  - 플래그 OFF分支도 host 복원을 동일하게 2회 확인.
  - 불필요한 `/data/ATSON` 잔존이 없도록 OFF에서 반드시 제거.

### 2.3 APK 자동 설치/갱신 사양 (SD 훅 스크립트에서 수행)
- 입력: `/storage/sdcard1/dashboard.apk` (파일명 고정, SD 루트). 예비로 `/storage/sdcard1/Stinger_Navigation/dashboard.apk`도 체크(실제 SD 레이아웃 확정 후 하나로).
- 사전 확인: `/system/bin/busybox`에 `md5sum`, `awk`, `sha1sum`, `stat` 존재 확인됨. `/system/bin/pm`, `/system/bin/am`은 스크립트 형태로 init(root) 컨텍스트에서 실행 가능(순정 `changebootpart.sh`도 `am broadcast`를 동일 환경에서 사용).
- 상태 저장(모두 `/data/local/stinger/`, root):
  - `dashboard.md5` : 마지막 성공 설치 APK의 md5
  - `hook.log` : 동작 로그(부팅 시각, 모드, 설치 결과)
- 로직(개념):
  ```
  APK=/storage/sdcard1/dashboard.apk
  PKG=<패키지명>; ACT=<런처 액티비티>
  if [ -f "$APK" ]; then
      NEW=$(/system/bin/busybox md5sum "$APK" | /system/bin/busybox awk '{print $1}')
      OLD=$(cat /data/local/stinger/dashboard.md5 2>/dev/null)
      INSTALLED=$(/system/bin/pm path "$PKG" 2>/dev/null)
      if [ -z "$INSTALLED" ] || [ "$NEW" != "$OLD" ]; then
          WAS_INSTALLED="$([ -n "$INSTALLED" ] && echo 1 || echo 0)"
          if /system/bin/pm install -r "$APK" >> log 2>&1; then
              echo "$NEW" > /data/local/stinger/dashboard.md5
              if [ "$WAS_INSTALLED" = "0" ]; then   # 첫 설치만 1회 실행
                  sleep 3
                  /system/bin/am start -n "$PKG/$ACT" >> log 2>&1
                  # 실패 시 1~2회 재시도
              fi
          fi
      fi
  fi
  ```
  - `pm install`은 백그라운드 서브셸에서 실행, 실패 시 md5를 저장하지 않으므로 다음 부팅에 자동 재시도.
  - APK가 없거나 변경 없으면 아무 것도 안 함.
  - 업데이트(변경) 시에는 재설치만 하고 재실행은 하지 않음(문서 “첫 설치 후 1회 실행”). 단 앱이 부팅마다 자동 실행을 원하면 앱 세션과 협의해 `LAUNCH_EVERY_BOOT` 옵션으로 확장.
  - 앱이 재부팅 후에도 떠 있어야 하면 앱 자체에 `BOOT_COMPLETED` 리시버를 넣거나 훅에서 매 부팅 실행하도록 결정 필요(앱 세션 협의 항목).

### 2.4 앱 세션과의 협의/인계 계약
- 필수 전달물: **`dashboard.apk`** 1개 (파일명 고정).
- 필수 메타데이터:
  - 패키지명 (`PKG`)
  - 런처 액티비티 컴포넌트 (`ACT`, 예: `com.example.dashboard/.MainActivity`)
  - `versionCode` (업데이트 시 증가), `minSdkVersion ≤ 17` (Android 4.2.2, API 17)
  - 서명: v1(JAR) 포함, **항상 같은 키**로 서명(키 분실 시 재설치 문제). `sharedUserId=android.uid.system` 금지.
  - LG 라이브러리는 `<uses-library android:name="com.lge.ivi" android:required="false"/>`.
  - 부팅 후 자동 실행이 필요한지 여부(없으면 훅은 첫 설치 1회만 실행).
- 첫 빌드(검증 ROM)는 패키지명 없이 진행 가능 → ADB 스위치만 실차 검증.

---

## 3. SD 카드 레이아웃 (최종)

**확인됨 (2026-12-28 실제 차량 SD 카드 `E:\` 확인):**
- PC 다운로드 폴더는 `C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\`이지만, **SD 카드에는 그 내용물이 루트에 바로** 복사되어 있음: `E:\BIN`, `E:\DATA`, `E:\vr2_6`, `E:\swversion`, `E:\upgrade.lgk`, `E:\Stinger_Navigation.ver`, `E:\HKMC_Navi_LCN.apk`.
- **`Stinger_Navigation\` 폴더를 SD에 새로 만들지 말 것.** SD 루트(=차량 `/storage/sdcard1`)의 `upgrade.lgk`와 `Stinger_Navigation.ver`를 교체하고, `stinger_hook.sh`/`dashboard.apk`/`ADB_ON`도 SD 루트에 둔다.
- 현재 E:의 `upgrade.lgk`/`.ver`는 순정(CRC 1331723460, SHA-256 `95ca9a38…`)임을 확인. 공간 29.81GB 중 18.24GB 여유.

```
[SD 카드 루트 = /storage/sdcard1 = PC의 E:\]
 ├─ upgrade.lgk                              ← 교체: 개조 ROM (SYST만 수정)
 ├─ Stinger_Navigation.ver                   ← 교체: upgrade.lgk CRC32 라인 갱신본
 ├─ stinger_hook.sh                          ← 부팅 훅 로직 (SD 루트)
 ├─ dashboard.apk                            ← 대시보드 앱 (SD 루트, V2에서 추가)
 ├─ ADB_ON                                   ← 개발용 ADB 플래그 (SD 루트, 평소엔 없음/삭제)
 ├─ BIN/ DATA/ vr2_6/ swversion/             ← 순정 그대로 (손대지 않음)
 └─ HKMC_Navi_LCN.apk                        ← 순정 그대로 (0 B 파일)
```
- 파일 교체 시 원본 `Stinger_Navigation.ver`/`upgrade.lgk`는 별도 폴더에 백업(원본 `NaU\Stinger_Navigation` 폴더는 그대로 보존).
- 커널/시스템에서 SD는 `/storage/sdcard1`로 마운트되므로 부팅 훅은 `/storage/sdcard1/stinger_hook.sh`, `/storage/sdcard1/dashboard.apk`, `/storage/sdcard1/ADB_ON`을 읽음(폴더명은 실제 SD에서 재확인).

### 3.1 PC `Kia Navigation Updater` 앱 주의점 (분석 결과)
- 설치 위치: `C:\Program Files (x86)\Navigation Updater\package\Navigation Updater.exe` (AutoEver/Hyundai, 실행 중), 로그: `C:\Program Files (x86)\Navigation Updater\log\Navigation Updater 2026_12_27-23.log`.
- 이 앱은 **다운로드 폴더(`C:\Users\sunwoo\Downloads\NaU`)의 `Stinger_Navigation.ver`를 서버 INF 메타데이터와 대조**한다:
  - 문자열: `[DOWNLOAD][VER][FILE][CHECK][WARNING] ... diff map/sw version`, `[ERROR] line(%d) diff path/name/version/crc/size`, `DownloadService::checkDownloadArchiveLast ... result(true/false)` — 즉 `.ver`의 각 줄 **CRC·크기**까지 INF 값과 비교함.
  - 로그(2026-12-27 23:07:27): `checkDownloadArchiveLast ... result(true)`, `createVerFile ... mVectorDownloadInfo.size: 355`, `verifyVerfile [DOWNLOAD][FILE][VER][VERIFY] not exist file Count(0)`.
  - 복사 단계에도 `CopyService`의 `FileCopyStateCRCError`/`FileCopyStateVerifyError`, `[MD5][COMPARE] origin md5 ... SD md5 ...`(원본 폴더 vs SD 복사본 비교) 코드가 있음.
- **결론/운용 규칙:**
  1. `SD 카드로 복사` 버튼은 **순정 상태의 `NaU` 폴더(수정 전)** 에서만 사용한다(또는 탐색기로 순정 폴더를 SD에 직접 복사).
  2. 수정 ROM(`upgrade.lgk`)과 갱신 `.ver`는 **SD 카드에 복사된 뒤 SD 위에서 직접 교체**한다. `NaU` 폴더의 원본은 그대로 보존(앱이 다시 열릴 때 `checkDownloadArchiveLast`/`createVerFile`가 수정본을 발견해 재다운로드/검증 실패할 수 있음).
  3. 수정한 `NaU` 폴더를 앱에 다시 물리지 말 것(앱은 `.ver` CRC 변경을 `diff crc`로 탐지). 차량에 꽂는 SD는 앱을 거치지 않고 탐색기에서 직접 파일 교체/추가.
  4. (선택) SD에서 `.ver`를 교체하지 않고 앱 복사 후 차량 업데이트가 `.ver` CRC를 검사하지 않는다는 전제로 진행할 수도 있으나, **`.ver` 2행 CRC32는 새 `upgrade.lgk`에 맞춰 갱신**하는 것이 안전(차량 측 `.ver` CRC 검사가 있더라도 통과).

---

## 4. 빌드 단계 (Phase)

### Phase 0 — 입력 동결 / 프리플라이트
- [x] SD에 들어갈 순정 페이로드 위치 확인: `C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\` 폴더(그 안에 `upgrade.lgk`, `Stinger_Navigation.ver`, `BIN/`, `DATA/`, `vr2_6/`).
- [ ] 실제 차량 SD 카드 루트에 `Stinger_Navigation\` 폴더가 동일하게 있는지, 남은 용량/백업 여부 확인.
- [x] 동일 버전 재설치 가능 확인(사용자 확인): UI가 경고만 하고 재설치를 허용 → **버전/지문 상향 불필요**, 원본 버전(`CK.KOR.SOP.061.250114`) 유지.
- [ ] 플래그 파일명/경로 확정: `/storage/sdcard1/ADB_ON` (SD 루트).
- [ ] ADB 모드 확정: 기본 USB device(`usb_device`/`mtp,adb`); TCP(NCM)는 옵션.
- [ ] 앱 세션에서 패키지명/런처 액티비티/서명키/부팅 자동실행 여부 회신(Phase 3 전까지).
- [ ] 도구 확인: 기존 `lgk_unpacker`/재암호화 스크립트, Python 3.12, SYST ext4 편집 방식 결정.
- [ ] 원본 백업 확인: `NaU\Stinger_Navigation\upgrade.lgk`(수정 금지) + 별도 SD/폴더 복사본.

### Phase 1 — ROM V1 빌드 (SD 훅 스텁 + ADB 플래그, 앱 설치 없음)
1. 순정 `upgrade.lgk` 복호화 → 평문 추출(원본 해시/파티션별 SHA-256 기록).
2. SYST ext4 이미지 추출 및 `changebootpart.sh`(1412 B) 교체본 작성:
   - 맨 앞: SD 훅 대기/실행 + SD 없을 때 순정 복원 인라인 블록(백그라운드 `( ... ) &`).
   - 그 아래: 순정 로직 원문 보존(공백/주석만 압축), **전체 정확히 1412 B**(부족분은 주석으로 패딩).
   - 파일 크기 동일 유지 → ext4 inode/블록맵/비트맵/디스크립터/체크섬 무변경(기존 SYST 빌드에서 검증된 방식).
   - 만약 1412 B에 도저히 안 들어가면: 예비안으로 ext4 편집 도구(debugfs/e2fsck, WSL 등)로 파일 크기 변경 처리 + SYST SHA-256 trailer 재계산. (1순위는 1412 B 동일 크기)
3. SYST 레코드 body 재구성: 수정 ext4 이미지 + 마지막 0x20 B = `SHA-256(ext4[0:size-0x20])` 재계산.
4. 평문 재구성(다른 7개 파티션 body는 원본 바이트 동일).
5. 원본 TER 헤더(+0x000~0x803) 유지, 동일 키로 AES-128-CTR 재암호화(파일 크기 1,206,704,697 B 유지).
6. `TER+0x7bd`(=`0x40a + (TER[0x404]%1000)`)에 새 암호문 본문 `[0, size−0x804)`의 FNV-1a 32bit 기록.
7. `Stinger_Navigation.ver` 2행 `upgrade.lgk` CRC32 필드 갱신(파일 크기 동일).
8. 빌드 산출물 폴더 생성(예: `C:\Users\sunwoo\Downloads\Stinger_SD_build\`): `upgrade.lgk`, `Stinger_Navigation.ver`, `README`, `MANIFEST`(SHA-256/CRC32/FNV/trailer/스크립트 해시).

### Phase 2 — SD 훅 v1(ADB 스위치만) + 호스트 검증
1. `stinger_hook.sh` v1 작성(플래그 ON/OFF, USB 호스트 복원/디바이스 전환, 로그/락). APK 설치 블록은 아직 없음.
2. 호스트 목(mock) 테스트:
   - PATH에 가짜 `setprop/getprop/setusbmode/stop/start/am/pm` 스크립트를 두고 분기별 검증:
     - ADB_ON 있음 → `usb_device` 기록, `persist.sys.usb.config=mtp,adb`, `setusbmode device` 호출
     - ADB_ON 없음 → `/data/ATSON`·`usb_mode.dat` 삭제, `stop adbd`, `iap2,ncm`, `setusbmode host`
     - SD 훅 없음 → ROM 인라인 fallback과 동일 동작
   - POSIX sh 문법 검사(가능하면 busybox ash/mksh로 `sh -n`).
3. ROM 검증 스위트:
   - 빌드 ROM 재복호화 → 원본 평문과 파티션별 비교(변경은 SYST 내 `changebootpart.sh` + SYST trailer + FNV/CRC뿐).
   - SYST trailer == `SHA-256(SYST body[:-0x20])`.
   - FNV-1a(ciphertext body) == `u32(TER+0x7bd)`.
   - 재언팩/복호화 오류 없음, 8개 파티션 레코드/크기 동일.
   - ext4 이미지에서 `changebootpart.sh` 추출해 내용·크기(1412 B) 일치 확인.
   - `.ver` CRC32/size 라인 일치.
4. **실차 1차 검증 (최대 불확실성 해소, 앱 없이):**
   - SD 카드 준비: 먼저 `Kia Navigation Updater` 앱(순정 상태의 `NaU` 폴더)으로 SD에 순정 패키지를 복사하거나 탐색기로 `NaU\Stinger_Navigation`의 내용물을 SD 루트에 직접 복사(실제 카드는 `E:\DATA`, `E:\upgrade.lgk`처럼 루트 직하). **그 다음 SD 위에서** `E:\upgrade.lgk`와 `E:\Stinger_Navigation.ver` 2개만 빌드본으로 교체(앱의 `SD 카드로 복사`를 수정본에 다시 사용하지 말 것 — §3.1), SD 루트(`E:\` = `/storage/sdcard1/`)에 `stinger_hook.sh`(v1) 복사. **처음엔 `ADB_ON` 없이** 부팅.
   - 차량 UI 업데이트(LGK 경로) 실행: "동일 버전" 경고 → 재설치 허용(사용자 확인됨). 전원 유지, SD 분리 금지.
   - 검증 A(플래그 없음): 부팅 후 CarPlay/무선 CarPlay 동글 정상 동작 확인. `getprop persist.sys.usb.config` = `iap2,ncm`, `sys.usb.mode` = `usb_host`, `/data/system/usb_mode.dat` 없음, `/data/ATSON` 없음.
   - 검증 B(플래그 ON): SD 루트에 빈 `ADB_ON` 생성 → 재부팅 → 노트북을 USB에 연결 → `adb devices -l`에서 `device` 확인 → `adb root` → `adb shell id` = `uid=0(root)` (`getprop sys.usb.mode` = `usb_device` 기대).
   - 검증 C(복귀): `ADB_ON` 삭제 → 재부팅 → CarPlay 정상 복귀 + `getprop`/파일 상태 순정 확인. ON/OFF 2회 반복해 잔존 상태 없는지 확인.
   - 실패 시: 원본 `upgrade.lgk`+`.ver`로 재플래시 → 순정 복귀. (동일 버전 재설치는 허용됨이 확인됐으므로 버전 상향은 불필요. 무결성 거부가 발생할 경우에만 예비안으로 main header fingerprint 날짜 상향 재빌드)

### Phase 3 — SD 훅 v2 (dashboard.apk 자동 설치) + SD 카드 완성
- [ ] 앱 세션에서 `dashboard.apk`, 패키지명, 런처 액티비티 수령.
- [ ] `stinger_hook.sh` v2: ADB 스위치 로직 + APK md5 비교/`pm install -r`/첫 설치 `am start`/로그.
- [ ] 호스트 목 테스트: 미설치→설치+1회 실행, 동일 APK 재부팅→무동작, APK 변경→재설치(재실행 없음), APK 없음→무동작, `pm install` 실패→md5 미저장(다음 부팅 재시도).
- [ ] SD 카드 최종 구성: 지도/패키지 + 빌드 ROM(Phase 1, 재플래시 불필요 — SD만 갱신) + `stinger_hook.sh` v2 + `dashboard.apk`.
- [ ] 실차 검증 (재플래시 없이 SD 파일 교체만으로):
  - 대시보드 미설치 상태에서 부팅 → 자동 설치 + 1회 실행 + 플로팅 버튼 표시 확인.
  - 재부팅(같은 APK) → 추가 설치/실행 없음, 앱 상태/버튼 유지 확인(앱의 부팅 지속성은 앱 세션과 확인).
  - APK를 새 versionCode로 교체 → 재부팅 → 업데이트 설치 확인(`dumpsys package` 버전).
  - `ADB_ON` 병행/제거 시나리오 재확인.
  - 로그(`/data/local/stinger/hook.log`) 및 `adb shell`로 설치 상태 확인.

### Phase 4 — 최종 패키징/문서
- [ ] 최종 SD 카드 내용 백업 이미지(폴더 구조/해시 목록).
- [ ] `README` 작성: 플래그 사용법(ADB_ON 생성/삭제 후 재부팅), CarPlay 복귀, 원복 절차(원본 ROM 재플래시), 알려진 제약(플래그 ON 중 CarPlay 불가, 실차 검증 결과).
- [ ] 빌드 매니페스트 보관: ROM SHA-256/CRC32/FNV/SYST trailer, `changebootpart.sh`/`stinger_hook.sh`/`dashboard.apk` SHA-256, `.ver` 라인.
- [ ] 원본 `upgrade.lgk`/`.ver` 백업을 SD와 차량 내 별도 보관.

---

## 5. 호스트/실차 검증 체크리스트 요약

### PC (플래시 전, 매 빌드)
- [ ] 빌드 ROM 복호화 성공, 8개 파티션 레코드/크기 원본과 동일
- [ ] 변경 범위: SYST의 `changebootpart.sh`(1412 B) + SYST SHA-256 trailer + TER FNV 슬롯 + `.ver` CRC32 **외 0**
- [ ] 그 외 7개 파티션 body 해시 원본과 일치
- [ ] `SHA-256(SYST body[:-0x20])` == 마지막 0x20 B
- [ ] `FNV1a(ciphertext[0:size−0x804])` == `u32(TER+0x7bd)`
- [ ] ext4에서 `changebootpart.sh` 추출 내용/크기 확인, 원본 로직 보존 확인
- [ ] `Stinger_Navigation.ver` CRC32==`zlib.crc32(upgrade.lgk)`, 크기 필드 일치
- [ ] `stinger_hook.sh` 목 테스트/문법 검사 통과

### 실차
- [ ] (1차) 개조 ROM 플래시 수용, 정상 부팅
- [ ] 플래그 없음: CarPlay 정상, 잔존 `/data` 상태 없음(`usb_mode.dat`/`ATSON` 없음, `persist.sys.usb.config=iap2,ncm`, `sys.usb.mode=usb_host`)
- [ ] 플래그 있음: USB ADB `device`, `adb root`/`id` root, USB ID `18D1:4E42` 확인
- [ ] 플래그 삭제 후 재부팅: CarPlay 정상 복귀(반복 2회)
- [ ] (2차) APK 자동 설치/1회 실행/변경 시 갱신/무변경 시 무동작
- [ ] 문제 시 원본 ROM 재플래시로 복귀 가능

---

## 6. 리스크 및 대응

| 리스크 | 영향 | 대응/완화 |
|---|---|---|
| 개조 ROM을 유닛이 거부(무결성) | 플래시 안 됨(벽돌 아님) | 동일 버전 재설치는 UI 경고 후 허용됨(확인). 무결성 거부 시 main header fingerprint 날짜 상향(또는 force/down) 재빌드. 원본 백업 유지 |
| SYST ext4 수정 오류 | 부팅 실패 가능 | **1412 B 동일 크기 in-place 교체**로 메타데이터 무변경 유지. SYST trailer 재계산. 원본 이미지/ROM 백업, 복구 리허설 |
| 부팅 훅이 부팅을 막음 | 부팅 지연/멈춤 | 훅은 백그라운드 서브셸 + 대기 루프에 타임아웃. 원본 `changebootpart`의 `am broadcast`는 그대로 수행. SYST만 수정해 커널/복구 영향 없음 |
| `H.aO()`/`default-adb`와 레이스 | ADB 안 켜지거나 CarPlay 복귀 실패 | 플래그 ON: `setusbmode device` 2회 재확인(+필요 시 `/data/ATSON` 관리). OFF: 명시적 host 복원 + `usb_mode.dat`/`ATSON` 삭제. SD 없을 때 ROM 인라인 fallback |
| `/data` 잔존 상태로 CarPlay 꺼짐(기존 USB 빌드 결함) | 순정 복귀 후 CarPlay 불가 | 플래그 OFF 부팅마다 강제 cleanup, SD 제거 시에도 인라인 fallback. ON/OFF 반복 시험 |
| `pm install`이 부팅 시 실패 | 앱 미설치 | boot_completed 이후 백그라운드 실행, 실패 시 md5 미저장 → 다음 부팅 재시도, 로그 기록. ADB 확보 후 수동 설치 가능 |
| 패키지명/액티비티 불일치 | 첫 실행 실패 | Phase 3 전 앱 세션과 계약 확정. `am start` 실패 로그/재시도 |
| SD 훅 스크립트 오류(vfat CRLF 등) | 훅 무동작 | LF/ASCII, `/system/bin/sh`로 실행, 호스트 목 테스트, SD 교체만으로 수정 가능 |
| SD 카드 분실/제거 | ADB OFF(순정 상태), 앱 갱신 중단 | 설계상 정상(ROM fallback으로 CarPlay 유지). 지도 데이터 포함 카드이므로 상시 삽입 전제 |
| 보안 | SD를 넣은 사람이 root 스크립트 실행 가능 | 개인 차량/개인 SD 전제. 필요 시 훅에 서명/해시 확인 추가 가능(선택) |

---

## 7. 즉시 다음 액션 (우선순위)

1. **SD 카드 실제 루트 구조 확인** (`Stinger_Navigation` 폴더/`Stinger_Navigation.ver` 위치, 남은 용량) — 빌드/스크립트 경로 확정.
2. **앱 세션에 요청**: `dashboard.apk`, 패키지명, 런처 액티비티, 서명키, 부팅 후 자동 실행 필요 여부. (Phase 3 입력)
3. **ROM V1 빌드**: 기존 `Stinger_ADB_build_SYST`의 SYST 1412 B 수정 방식을 재사용해 `changebootpart.sh`를 “SD 훅 스텁 + 순정 복원 fallback”으로 교체하고 재패키징·PC 검증. (`ADB_ON` 플래그로 USB device ADB ON; 없으면 CarPlay/순정 복원)
4. **SD 훅 v1 + 실차 1차 검증**: 플래그 없음(CarPlay) → `ADB_ON`(USB ADB) → 제거(CarPlay 복귀) 순서로 시험.
5. 검증 통과 후 **SD 훅 v2(APK 자동 설치)** 추가 — 재플래시 없이 SD 파일 교체만으로 완료.
