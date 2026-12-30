# 설치 및 사용 가이드

대상: 2018 Kia Stinger (CK) 표준형 5세대 내비 (`LGE koecn`, TCC893X, Android 4.2.2)
펌웨어 기준: `CK.KOR.SOP.061.250114.STD_M`

> 이 저장소에는 순정 펌웨어/지도 데이터는 포함되지 않습니다. 사용자가 정식 경로로 받은 순정 업데이트 패키지로
> 직접 ROM을 빌드해야 합니다(빌드는 [`docs/BUILD.md`](docs/BUILD.md) 참고).
> 대시보드 앱은 [`apps/`](apps/)에 소스·릴리스 APK(`apps/dashboard.apk`)·문서가 분리되어 있습니다.

**ROM 빌드 (Windows, 일반 사용자):** PowerShell 5.1만 있으면 됩니다. 순정 `upgrade.lgk`와
`Stinger_Navigation.ver`를 준비한 뒤:

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\rom\build\Build-Rom.ps1 `
  -StockLgk "D:\stock\upgrade.lgk" -StockVer "D:\stock\Stinger_Navigation.ver" -OutDir ".\Stinger_SD_build"
```

`Stinger_SD_build\`에 `upgrade.lgk`, `Stinger_Navigation.ver`, `stinger_hook.sh`가 생성됩니다.
순정 펌웨어 해시가 다르면 자동으로 중단됩니다.

## 1. 준비물 / 백업

- 순정 `upgrade.lgk`, `Stinger_Navigation.ver` 원본 (복구용, 최소 2곳에 보관)
- 개조 ROM: `upgrade.lgk`, `Stinger_Navigation.ver`
- SD 부팅 훅: `stinger_hook.sh` (V2 권장)
- 대시보드 앱: [`apps/dashboard.apk`](apps/dashboard.apk) (v3.4.4, 직접 빌드하려면 [`apps/README.md`](apps/README.md))
- 상시 꽂혀 있는 차량용 SD 카드 (지도 데이터 포함)

## 2. SD 카드 레이아웃 (실차 확인됨)

차량의 `Kia Navigation Updater` 또는 탐색기로 순정 패키지를 SD에 복사하면, SD 루트에는
`Stinger_Navigation` 폴더가 아니라 **그 내용물이 바로** 들어갑니다.

```
SD 카드 루트 (= /storage/sdcard1)
├─ upgrade.lgk               ← 빌드한 개조 ROM으로 교체
├─ Stinger_Navigation.ver    ← 빌드 시 갱신된 .ver로 교체
├─ stinger_hook.sh           ← SD 부팅 훅 (V2 권장)
├─ dashboard.apk             ← 대시보드 앱 (apps/dashboard.apk, 훅 V2가 자동 설치/실행)
├─ stinger_log.sh / LOG_COPY ← (선택) 앱 로그 SD 자동 복사 — apps/sd-card/ 참고
├─ ADB_ON                    ← 개발용 ADB를 켤 때만 만드는 빈 파일 (평소 없음)
├─ BIN/ DATA/ vr2_6/ swversion/   ← 순정 지도 데이터 (손대지 않음)
└─ HKMC_Navi_LCN.apk
```

### SD 복사 시 주의 (PC `Navigation Updater`)

- PC `Kia Navigation Updater`의 "SD 카드로 복사"는 **순정 상태의 다운로드 폴더로만** 사용하세요.
  이 앱은 `.ver`의 CRC/크기를 서버 INF와 대조하고 복사 후 검증도 수행합니다.
- 앱으로 순정 복사를 끝낸 뒤, **SD 위에서 직접** `upgrade.lgk` / `Stinger_Navigation.ver`를
  빌드본으로 교체하고 `stinger_hook.sh` / `dashboard.apk`를 추가하세요.
- 앱을 종료한 상태에서 SD를 안전하게 제거(`USB 안전하게 제거`)한 뒤 차량에 꽂으세요.

## 3. 차량 업데이트

1. 시동을 걸거나 ACC를 유지하고(가능하면 배터리 충전 상태) SD를 차량에 꽂습니다.
2. 차량 UI의 업데이트 메뉴(설정 → SW 정보/업데이트 등, 평소 SD로 펌웨어 업데이트하던 메뉴)에서
   **업데이트 실행**.
3. "이미 같은 버전" 경고가 나오면 **재설치/계속**을 선택합니다.
4. 진행 중에는 **전원을 끄거나 SD를 분리하지 마세요.** 완료 후 자동 재부팅까지 기다립니다.

## 4. 부팅 훅 동작

`/system/bin/changebootpart.sh`가 부팅 완료(`sys.boot_completed=1`) 시
`/storage/sdcard1/stinger_hook.sh`를 백그라운드로 실행합니다.

- **`ADB_ON` 없음 (기본)**  
  순정 host/CarPlay 상태 복원: `stop adbd`, `/data/ATSON`·`/data/system/usb_mode.dat` 삭제,
  `persist.sys.usb.config=iap2,ncm`, `setusbmode host` (8초 후 재확인).
- **`ADB_ON` 있음 (개발용)**  
  USB device ADB 모드: `/data/ATSON` 생성, `usb_mode.dat=usb_device`,
  `persist.sys.usb.config=mtp,adb`, `setusbmode device` (8초 후 재확인).  
  이 상태에서는 CarPlay/무선 CarPlay 동글이 비활성화되고, 노트북을 USB로 직결해 ADB를 씁니다.
- **훅 V2의 앱 설치/실행**  
  `/storage/sdcard1/dashboard.apk`의 MD5를 `/data/local/stinger/dashboard.md5`와 비교해
  미설치이거나 해시가 다를 때만 `pm install -r` 실행(`pm install` 출력에 `Success`가 있을 때만
  MD5 저장). 이후 매 부팅 `com.stinger.dashboard/.MainActivity`를 실행합니다.
  **같은 APK면 매 부팅 재설치하지 않습니다.**
- 로그: `/data/local/stinger/hook.log`
- USB OBD를 쓸 때는 `ADB_ON`을 빼고 부팅해 host 모드로 두고, OBDLink EX를 CarPlay 동글 없이 직결합니다.
  앱의 OBD·USB·로그 설명은 [`apps/README.md`](apps/README.md), [`apps/docs/CHANGELOG.md`](apps/docs/CHANGELOG.md) 참고.

플래그(`ADB_ON`) 변경은 SD에서 파일을 만들거나 지운 뒤 **재부팅**해야 적용됩니다.

## 5. ADB 사용 (개발용)

1. SD 루트에 빈 파일 `ADB_ON` 생성 → 차량 재부팅
2. 노트북을 차량 USB 포트에 연결 (USB ID `18D1:4E42`)
3. `adb devices -l` → `device` 확인 후:
   ```bash
   adb root
   adb shell id
   adb install -r dashboard.apk
   ```
4. 개발 종료 후 SD에서 `ADB_ON` 삭제 → 재부팅 → CarPlay 복귀

Windows 드라이버 등 자세한 내용은 [`docs/ADB.md`](docs/ADB.md)를 참고하세요.

## 6. 복구

- 원본 `upgrade.lgk` + `Stinger_Navigation.ver`로 동일하게 다시 업데이트하면 순정으로 복구됩니다.
- `ADB_ON`을 지우고 재부팅하면 ADB OFF / 순정 host(CarPlay) 상태로 돌아갑니다.
- 업데이트 중 문제가 생기면 전원을 유지한 채 화면 문구를 확인하고, 순정 ROM으로 재시도하세요.

## 7. 업데이트 후 확인 체크리스트

- [ ] 정상 부팅, CarPlay(또는 무선 CarPlay 동글) 동작
- [ ] `getprop persist.sys.usb.config` = `iap2,ncm` (ADB_ON 없음)
- [ ] `/data/ATSON`, `/data/system/usb_mode.dat` 없음 (ADB_ON 없음)
- [ ] `ADB_ON` 생성 후 재부팅 시 `adb devices -l`에 `device` 표시
- [ ] `dashboard.apk` 자동 설치/실행 및 재부팅 후 유지
- [ ] `ADB_ON` 삭제 후 재부팅 시 CarPlay 복귀
