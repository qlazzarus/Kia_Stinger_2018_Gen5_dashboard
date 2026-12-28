# 스팅어 대시보드 앱 변경 기록

대상: `apps/app` (원래 로컬 작업 경로: `stinger-dashboard\app`)
마지막 빌드: v2.5 (versionCode 16), 2026-12-28

이 문서는 앱 작업 이력과 OBD 요청표·제약을 기록한 것이다(저장소에서는 `apps/docs/CHANGELOG.md`).
SD카드로 주행 기록을 옮기는 방법은 [`../sd-card/README.md`](../sd-card/README.md), 실차 검증 요약은 [`VEHICLE_TEST.md`](VEHICLE_TEST.md)에 있다.

---

## 0. v1.5 변경 (versionCode 6, 2026-12-28 실차 로그 기반 1단계)

실차 주행 기록(`E:\StingerDash`: `drive_*.csv` 11개, `sig_*.csv` 13개, `hook.log`)을 분석해 1단계 개선을 적용했다.

### 로그로 확인된 것

- 블루투스 자동 PIN 페어링은 성공했다. 17:57:38 `페어링 중… PIN 자동 입력` → 17:57:54 `연결됨 · Android-Vlink`(`ELM327 v2.3`),
  18:05:30 재연결 3초, 18:13:11 → 18:13:13. 18:13:15–18:27:28 주행(427행)에서 RPM·냉각수·미션오일·기어/락업·순간소모량·DPF 온도/차압/잔량·흡기온·TPMS·대기압이 99% 이상 채워졌다.
- USB는 로그에 `연결됨 · USB…` 성공 기록이 한 번도 없고 `USB 권한을 허용해 주세요` ↔ `USB OBD 어댑터를 찾지 못했습니다`만 반복됐다.
  v1.4에서 넣은 `UsbGrant`가 권한을 부여했는지는 로그가 없어 확인할 수 없었다.
- 배터리 `22ED27`은 전압·전류·온도 자리에 raw 0xFF를 줘서 `18.75V(=255×0.05+6)`, `25.5A(=255×0.1)`, `87.5°C(=255×0.5−40)`라는
  있을 수 없는 값이 표시됐다. 잔량 55%, 수명 93%, 용량 90Ah는 합리적인 값이라 유지한다.
- TPMS는 시동/재연결 직후 1~2.5분 동안 raw 0을 줘 `0 psi / -50°C`로 표시됐다(18:13:26~18:14:27 등).
- 남은 연료는 30초 폴링 값이 17~27L 사이에서 최대 8L씩 출렁였고, 항목이 `fast=true`(2.5초 유효)여서 427행 중 31행만 표시됐다.
  재생 여부도 5초 DPF 폴링에 `fast=true`여서 427행 중 99행만 산발적으로 표시됐다.
- DPF 차압이 음수(`-5.098`, `-0.784 hPa`)로 나왔다. DPF 잔량은 20분 주행 동안 `5.047 g` 고정이었다(장시간 확인 필요).
- 부스트(`010B`)는 1/319행, EGR(`0169`/`012C`/`012D`)은 0/427행이었다. 원본 응답이 기록되지 않아 미지원/무응답 구분이 불가능했다.
- 재시동(18:04:05) 직후 블루투스 자동 연결이 `read failed`로 두 번 실패했다.
- `stinger_log.sh`가 첫 회차 뒤 `sig_*.csv`를 복사하지 않아 SD의 `sig_181300.csv`가 23줄(18:13:15)에서 끝났고, 같은 주행 CSV는 18:27:28까지 427행이었다.

### 적용한 개선

- **배터리**: OBD 배터리 6개 값(`bv/ba/bs/bt/bh/bc`)에서 raw 255를 값 없음으로 처리한다. 전압은 표준 PID `0142`(제어기 전압, BE16×0.001V)를
  `22ED27` 다음 대체 출처로 추가했다. `22ED27`·`0142`·그 밖의 요청은 연결 중 명령별 첫 응답 원문을 `sig_*.csv`에 `obd rx …`로 남기고,
  임포트 가이드에 적힌 배터리 DID `22ECD0`은 값에 쓰지 않고 원문만 `obd probe 22ECD0 …`로 기록한다.
  `calc()`는 프레임이 살아 있어도 값이 무효(raw<0)면 다음 출처를 시도한다(배터리 0xFF → 0142 대체가 실제로 동작).
- **TPMS**: 압력·온도 raw 0/255를 값 없음으로 처리하고, 어댑터가 연결된 뒤 센서 값이 아직 없으면 타이어 화면과 신호 확인 행에 `연결 중`을 표시한다.
  `0 psi / -50°C` 표시는 없앴다.
- **폴링 주기**: `22ED94`(DPF 잔량) 5초→30초, `22E0F1`(DPF 온도·차압·흡기온·재생 추정) 5초→30초, `22B002`(연료 잔량) 30초→60초, `0142`는 30초.
- **표시 유지**: 항목별 유효 시간을 출처와 폴링 주기에 맞췄다(`Model.limit()`). 1분 주기 연료는 75초, 30초 주기 DPF는 60초까지 유지한다.
  `left`(남은 연료)는 `fast=false`로 바꿨고, `regen`은 CAN `0x492` 대체 출처의 2.5초 신호 끊김 판정은 유지하되 OBD DPF 출처는 60초 유지해 폴링 사이 깜빡임을 없앴다.
  `dim()`도 같은 한계를 쓴다.
- **연료 잔량 거르기**: `Model.fuelSample()`을 추가했다. 정차 중(속도<1 km/h)에는 센서 값을 그대로 쓰고, 주행 중에는 최근 5표본 중앙값을 쓰되
  한 표본에 2L(0.5L 단위 4) 넘게 움직이지 않게 제한한다.
- **DPF 차압**: 계산 결과가 음수면 0으로 보정한다.
- **지원 PID 진단·표시**: 연결 직후 `0100/0120/0140/0160` 지원 비트맵을 읽어(`Obd.supportProbe()`, `Obd.supports()`, `Obd.baseOf()`) 미지원 표준 PID는 요청에서 빼고
  `obd pids unsupported …`로 기록한다. 신호 확인 화면에서는 지원 비트맵 또는 부정 응답(`7F`)으로 확인된 요청을 `미지원`으로 표시한다.
- **원문 로그**: 연결 중 명령별 첫 응답을 `obd rx <cmd> <OK|NONE|REFUSED|BUS|BAD> [code] <ms>ms <raw>`로 남긴다.
  USB 장치 목록과 권한 여부 변화는 `obd usb list 0403:6015:ok|no …`로 남긴다.
- **블루투스**: PIN 첫 시도가 `0000`이던 순서를 `1234`→`0000`으로 고쳤다. 시동 ON 뒤 첫 연결은 5초 기다리고(`연결 준비…`),
  소켓 연결 실패(`▲ 블루투스 연결 실패`)와 어댑터 초기화 실패(`▲ 어댑터 초기화 실패`)를 구분해 기록한다.
- **USB 진단**: `UsbGrant`가 `/data/local/stinger/usb_grant.log`에 시작·서비스·장치·권한 부여 결과·예외를 남긴다.
  훅의 `usb_grant_loop`는 시작·대기·종료 코드를 `hook.log`에 남기고 `ANDROID_ROOT=/system`, `ANDROID_DATA=/data`를 명시한다.
  `stinger_log.sh` 첫 회차가 `usb_grant.log`도 SD로 복사한다. **USB 연결 성공은 아직 실차에서 확인하지 않았다.**
- **SD 로그 복사**: `stinger_log.sh`의 `look()`이 매 회차 `sig_*.csv`도 증분 복사하도록 고쳤다(주행 중 연결 로그가 SD에 남는다).
- **버전**: versionCode 6 / versionName 1.5, `Ui.VERSION = "1.5"`. CoreTest **442 checks, 0 failed**.

---

## 0b. v1.6 변경 (versionCode 7, 2026-12-28 2차 주행 로그 기반)

2차 주행 기록(`drive_20261228_191028/191211/191216.csv`, `sig_20261228_191027/191211.csv`, `hook.log`, `usb_grant.log`)을 분석해 적용했다.

### 로그로 확인된 것

- **USB 권한 도우미의 원인 확정**: `usb_grant.log`가 매번 `fatal NoSuchMethodException: getDeviceList []`로 끝나고 `hook.log`에 `usb_grant: helper exited rc=0`이 반복됐다.
  이 내비(LGE)의 `IUsbManager`는 AOSP 4.2의 `getDeviceList()`가 아니라 **`getDeviceList(out Bundle)`**이다(펌웨어 `IUsbManager.smali`·`UsbManager.smali`에서 확인).
  앱 쪽에는 `obd usb list 0403:6015:no`가 찍혀 OBDLink EX(FTDI)는 인식되지만 권한만 없는 상태였다.
- **지원 PID**: `0100 983BA013`, `0120 B819A011`, `0140 CCD3009D`, `0160 EFFFFFF3` → 표준 PID는 모두 지원으로 나옴(`obd pids unsupported none`).
  `22ECD0`은 `REFUSED 31`(요청 범위 밖) → 배터리 DID는 `22ED27`이 맞다.
- **EGR**: `0169`는 `7E803416900`처럼 **1바이트 `00`만** 응답(목표·실제·오차 자리 없음). `012C`(목표 `30`/`2F`)·`012D`(오차 `7F`/`7C`)로 계산한 EGR 실제·목표·오차는 18~23% 사이에서 움직였지만 신뢰할 수 없다는 판단에 따라 **EGR 항목·요청·화면을 삭제**했다.
- **배터리**: `22ED27` 원문에서 b6·b7·b8이 `FF FF FF`, b9=55, b10=93, b20=90임을 확인. 전압은 `0142` 응답(`7E8044142391C` → 14.62V)으로 14.3~14.52V가 표시됐고, 전류·온도는 빈칸이 됐다.
- **DPF·연료·TPMS**: DPF 잔량 5.047g 고정, `22ED03` 32.768→33.28km, 연료 잔량 20.5→21L(60초 폴링·거르기 동작), TPMS는 19:15:18/19:15:35에 첫 값 수신.
- **부스트**: `010B` 첫 응답 로그가 없고 CSV도 빈칸. v1.5 `Poll`의 빠른 요청 순번(`turn`)이 due 필터 때문에 밀려 MAP이 거의 요청되지 않았다(아래에서 수정).
- **폴링 한계**: 요청마다 `loop()`의 `sleep(150)` + 응답시간(010C 80~106ms, 015E 105ms, 2201A0 230~233ms, 22E0F1 137~173ms)이 붙어 느린 값 1개가 약 1.1초마다 처리됐다.
  EGR 3개(각 3초)·010D(1초)가 느린 큐를 채워 30초 주기 DPF도 실제로는 평균 33~38초가 됐다. 19:13 세션에서 `22E0F1` 첫 응답은 19:13:17, DPF 온도가 바뀐 것은 19:16:14였다.

### 적용한 개선

- **USB(LGE `getDeviceList(Bundle)`)**: `UsbGrant`가 `IUsbManager.getDeviceList(Bundle)`을 리플렉션으로 먼저 찾고, 없으면 AOSP `getDeviceList()`를 쓴다. `usb_grant.log`에 `usb service ok getDeviceList(Bundle)`을 남긴다. 앱 쪽 `obd usb list 0403:6015:no` → `:ok`가 되면 권한이 부여된 것이다(실차 재확인 필요).
- **EGR 삭제**: `Obd`에서 `0169`/`012C`/`012D` 요청·상수 삭제, `Items`에서 `egr`/`cmd`/`egerr` 항목 삭제(41개→**38개**, CSV 49열→**46열**), `Model.A_EGR_ACT`·`Src.A_EGR_ACT` 삭제, `Ui` DPF 화면 EGR 패널 삭제(부스트 패널을 전체 너비로 확장). 신호 확인 DPF 그룹은 6개 항목이 됐다.
- **속도 대체 요청 제거**: CAN 속도가 동작하므로 `010D`/`Obd.SPD`와 `spd` 항목의 OBD 대체 출처를 삭제(느린 큐 1초 주기 1개 제거).
- **DPF 온도·차압 빠른 우선 폴링**: `22E0F1` 주기 30초→**1초**, `Obd.Req.prio=1`로 우선. `Poll.next()`를 다시 써서
  빠른 요청은 전체 목록을 순번대로 돌고(요청이 due가 아니어도 순번이 밀리지 않음), 빠른 한 바퀴 뒤 느린 요청은 **prio가 큰 것 → 오래 기다린 것** 순으로 고른다.
  `ObdLink.loop()`의 `sleep(150)`은 `sleep(20)`으로 줄였다.
  측정 응답시간(22E0F1 137~173ms, 010C 80~106ms, 015E 105ms, 2201A0 230~233ms)으로 새 스케줄을 계산하면 `22E0F1`은 평균 **1.3~1.5초**, 최대 **1.8초** 안에 갱신되고 RPM·소모량·미션은 0.5~0.9초, 냉각수 등 다른 느린 값은 3~4초(부하 시 최대 10초 안팎)를 유지한다.
  **마지노선은 2초**로 잡았다: 재생 판정(≥550°C 1초 유지, 꺼짐 5초 확인)과 차압·온도 표시 모두 2초를 넘으면 중간 변화를 놓치기 시작한다. 1초보다 짧게(0.5초) 묻는 것은 22E0F1 응답(약 150ms)과 RPM·소모량 갱신을 희생해야 해서 이득이 없다.
- **버전**: versionCode 7 / versionName 1.6, `Ui.VERSION = "1.6"`. CoreTest **436 checks, 0 failed** (EGR 시험 제거, DPF 1초·우선순위·빠른 요청 순번 시험 추가).

---

## 0c. v1.7 변경 (versionCode 8, 2026-12-28 부스트·MAF·OBDb 확인)

- **부스트 계산**: 표준 `010B`(MAP, kPa)에서 표준 `0133`(대기압, kPa)를 빼서 bar로 바꾼다. `0133`을 `baro` 항목의 새 기본 출처로 넣고, 기존 `22ED01`(b9×13.72549 hPa)과 CAN `0x545`는 뒤의 대체 출처로 남겼다. `010B`·`0133` 모두 2차 로그의 지원 비트맵(`0100 983BA013`, `0120 B819A011`)에서 지원으로 확인됐다.
- **공기량(MAF)**: 표준 `0110`(BE16×0.01 g/s)을 10초 주기로 추가해 `maf` 항목(공기량 g/s)으로 표시·CSV 기록한다(부스트 누설 확인용). 값 39개(CSV 47열).
- **저장 형식 4**: 대기압 기본 출처가 바뀌어 format을 4로 올렸다. 예전 format 3 파일은 손대지 않은 대기압 출처만 `0133`으로 옮기고, 사용자가 고친 값은 유지한다.
- **OBDb/Kia-Stinger 확인(DID, 7E0, 서비스 22)** — 데이터 출처 OBDb/Kia-Stinger (CC BY-SA 4.0):
  - `22E003`: Boost pressure upstream(실제, payload 비트 280~295)과 desired(목표, 비트 312~327). 16비트 리틀엔디언, ×39/500(단위는 OBDb에도 unknown, 0~5111). OBDb에서 2020~2021·2023 지원, **2018~2019는 tester needed**라서 값에 바로 쓰지 않고 연결 때 `obd probe 22E003 …`로 원문만 기록한다.
  - `22E021`(응답 69바이트 멀티프레임, OBDb 2018 테스트 케이스 있음): Turbo boost gauge pressure(비트 64~79, LE16 ÷831.55690902 −12 psi), Waste gate voltage(비트 392, LE16 ×10/65535 V), Waste gate/VGT duty(비트 408, LE16 ×200/65535 %), position(비트 424), setpoint(비트 440). 응답이 커서 지금은 `obd probe 22E021 …`로 원문만 기록하고, 다음 로그에서 2018 실차 응답을 확인한 뒤 항목화한다.
  - `22ED94` DPF soot mass, `22ED03` DPF regen distance/DPF 온도/재생 상태/O2 등도 OBDb 정의와 대조했다. 현재 `22ED03`에서 재생 후 주행거리(b45..b47)·차압(b36)을 쓰고, OBDb의 `STINGER_DPF_REGEN_ST`(비트 431)는 후보로 남겨둔다.
- **DPF 화면**: 부스트 패널에 `공기량 g/s`를 표시한다. EGR은 없는 상태 그대로다.
- **버전**: versionCode 8 / versionName 1.7, `Ui.VERSION = "1.7"`. CoreTest **443 checks, 0 failed** (`0133` 대기압·`010B−0133` 부스트·`0110` MAF·format 4 시험 추가).

---

## 0d. v1.8 변경 (versionCode 9, 2026-12-28 폴링 타임테이블 조정)

- **MAF(`0110`)를 느린 요청 → 빠른 요청**으로 옮겼다(악셀 개도·부하에 민감하므로 ~1초마다).
- **DPF(`22E0F1`)도 빠른 순환**으로 옮겼다. DPF 온도와 차압은 **같은 `22E0F1` 응답**에 들어 있어(온도 b32, 차압 b31) 차압만 빠르게 하고 온도만 10~20초로 늦출 수 없다. 대신 `22E0F1`을 빠른 순환에 넣어 차압·온도 모두 매 바퀴(약 1.1초) 갱신하고, 온도는 빠른 편이므로 그대로 둔다. 다른 DPF 값(잔량 `22ED94`, 재생 후 주행 `22ED03`)은 30초 느린 요청으로 남긴다.
- `ObdLink.loop()` 요청 사이 `sleep`을 20ms → 10ms로 줄였다.
- 항목 유효시간(`Model.limit()`): 빠른 요청에서 오는 느린 항목(미션오일·DPF 온도/차압 등)은 `FAST_MS(2.5초)`가 아니라 `SLOW_MS(60초)`까지 유지한다. `regen` 항목은 `fast=false`로 바꿔 같은 기준(60초)을 쓴다.
- 새 타임테이블(측정 응답시간 기준 계산, 부스트 항목 켜짐 포함):
  - 빠른 순환: `010C` RPM(응답 ~100ms), `010B` MAP(~150ms), `0110` MAF(~110ms), `015E` 연료소모율(~105ms), `2201A0` 미션(~230ms), `22E0F1` DPF 온도·차압(~155ms) → 실제 갱신 **약 0.9~1.1초**, 최대 약 1.9초
  - 느린 한 칸(빠른 한 바퀴마다 하나): 냉각수 3초(실제 ~3.4초), TPMS 10초(~10.3초), DPF 잔량·재생 후 주행·배터리·제어기전압·대기압 30초(~30.7초), 연료 잔량 60초(~61초)
  - 부스트 항목이 꺼져 있으면 빠른 순환이 5개라 더 빨라진다(DPF ~0.9초, MAF ~0.8초)
- **버전**: versionCode 9 / versionName 1.8, `Ui.VERSION = "1.8"`. CoreTest **443 checks, 0 failed**.

---

## 0e. v1.9~v2.0 변경 (versionCode 11, 2026-12-28 느린 요청 재배치)

- **미션(`2201A0`)을 빠른 요청 → 느린 요청 3초**로 옮겼다. 미션오일·기어·락업은 느려도 된다고 해서이며, 응답이 230ms로 무거워 빠른 순환에서 빼면 DPF·MAF·RPM이 더 빨라진다.
- **DPF 온도·재생 추정**: 차압과 같은 `22E0F1` 응답에 들어 있어 차압을 빠르게 하면 온도·재생 추정도 같이 빠르게 갱신된다(별도 요청이 아니라 버스 부하 증가 없음).
- **DPF 잔량(`22ED94`) 30초→60초**, **DPF 재생 후 주행(`22ED03`) 30초→2분**, **대기압(`0133`, `22ED01` 대체) 30초→60초**.
- **냉각수(`0105`) 3초→10초**, **TPMS(`22C00B`) 10초→30초**.
- v2.0 타임테이블(측정 응답시간, 10ms 간격, 부스트 항목 켜짐 기준 계산):
  - 빠른 순환(5개): `010C` RPM(~0.7초), `010B` MAP/부스트(~0.7초), `0110` MAF(~0.8초), `015E` 연료소모율(~0.85초), `22E0F1` DPF 차압·온도(~0.9초, 최대 ~1.4초)
  - 느린 요청(빠른 한 바퀴마다 하나): `2201A0` 미션 3초(~3.5초), `0105` 냉각수 10초(~10초), `22C00B` TPMS 30초(~30초), `22ED27` 배터리 30초, `0142` 제어기전압 30초, `22ED94` DPF 잔량 60초, `0133`·`22ED01` 대기압 60초, `22B002` 연료 60초, `22ED03` 재생 정보 2분
- **버전**: versionCode 11 / versionName 2.0, `Ui.VERSION = "2.0"`. CoreTest **448 checks, 0 failed**.

---

## 0f. v2.1 변경 (versionCode 12, 2026-12-28 장시간 주행 로그 반영)

실차 USB 장시간 주행 로그(`drive_20261228_194312` 37분·16.08km, `202716` 21분·13.6km, `210738` 8분)에서 확인한 문제를 반영했다.

- **USB 재연결 백오프·로그 억제**: USB 장치가 빠지거나 `CAN ERROR`(BUS)가 반복될 때 1→2→4→8→15초로 재시도 간격을 늘리고(`ObdLink.backoff()`),
  probe가 BUS를 받으면 나머지 probe를 즉시 중단한다. BUS가 반복되는 동안 명령별 첫 응답 원문 로그를 첫 실패만 남긴다(19:44 실차 로그에서 86초 동안 427줄 쌓이던 것 억제).
- **확장 DID probe 제거**: `22ECD0`·`22E003`·`22E021`은 이 2018 차량에서 모두 `REFUSED 31`로 확인되어 연결 때 probe를 보내지 않는다(`Obd.diagProbe` 삭제). 목표 부스트/VGT 듀티는 해당 DID로는 못 얻는다.
- **연료 잔량 필터 강화**: 실차 로그에서 정차 중(0 km/h)에도 19.5~26 L로 출렁여 기존 "정차 시 즉시 반영"이 오히려 큰 점프를 만들었다.
  정차 여부와 관계없이 최근 5표본 중앙값을 쓰고 한 표본(1분)에 **0.5 L(0.5 L 단위 1)** 넘게 움직이지 않는다.
  시동을 껐다 켜거나 주유한 뒤처럼 5분 넘게 표본이 없었다가 오면 새 기준값으로 바로 맞춘다.
- **DTE 0 꼬리값 제거**: 시동을 끈 뒤 CAN `0x5D7`이 주행가능거리 0을 보내 CSV에 0이 남던 문제를 `F_DTE` 0 무효 처리로 고쳤다.
- **부스트 게이지 눈금 조정**: 실차 데이터 최대 부스트는 **1.53 bar**(최저 −0.44 bar)였다. 표준 `010B` MAP가 1바이트(kPa)라 255 kPa(≈1.54 bar, 대기압 1013 hPa 기준)가 상한이다.
  DPF 화면 게이지 범위를 기존 −1~+2 bar에서 **−0.8~+1.6 bar**(눈금 −0.8 / 0 / +0.8 / +1.6)로 맞췄다.
- **남은 과제(다음 논의)**: 다른 OBD 진단기 응답이 섞일 때 `Elm.parse`가 남의 멀티프레임 응답을 무시하는 보강은 이번에 하지 않았다(사용자와 별도 논의 후).
- **버전**: versionCode 12 / versionName 2.1, `Ui.VERSION = "2.1"`. CoreTest **450 checks, 0 failed** (연료 정차 비반영·5분 후 기준 재설정·DTE 0 무효 시험 반영).

---

## 0g. v2.2 변경 (versionCode 13, 2026-12-28 다른 OBD 진단기 공존)

v2.1 위에 만든 `double-obd` 브랜치에서 개발·PC 시험한 다른 OBD 진단기 공존 기능을 v2.2로 합쳤다.
상세 설계·한계·실차 확인 항목은 [`DOUBLE_OBD.md`](DOUBLE_OBD.md)(저장소에서는 `apps/docs/DOUBLE_OBD.md`)에 있다.

- **응답 혼입 파서 보강 (`Elm.parse`, `Poll`)**: 남의 멀티프레임 응답을 첫 프레임 모양(`41 PID`/`62 DID`/`7F sid`)으로 구분해 무시하고,
  우리 응답 뒤에 섞인 남의 응답은 `Reply.foreign`으로 표시한다. `7F`는 요청 번호가 없어 우리 것으로 보고 `Poll`이 2번 연속일 때만 미지원 확정(`never(key)`), 혼입 시 `resetMiss()`.
- **엿듣기 (`Sniffer`, `SniffGate`, `Elm` ATMA, `ObdLink`, `Core`)**: `foreign`을 감지하면 즉시 능동 요청을 멈추고 `ATMA`로 엿듣는다.
  Bluetooth 대역폭을 위해 수신 필터 `ATCRA7EX`(ECM·TCU) → 실패 시 `7E8` → `ALL`; 다른 OBD 통신이 10초 끊기면 능동 요청 1회 재시도,
  연속 충돌 시 20→40→60초, 30초 깨끗하면 초기화. 엿들은 응답은 `onSniff(key, data)` → `Model.frame`으로 같은 항목에 반영한다.
- **로그**: `obd ▲ 다른 OBD 응답 감지 → 엿듣기(ATMA)`, `obd 연결됨 · 엿듣는 중(ATMA 7EX)`, `obd sniff <명령> <n>B`(키마다 첫 응답), `obd 엿듣기 끝(N개 응답) → 능동 재시도`.
- **PC 시험**: CoreTest **568 checks, 0 failed**(Elm.parse foreign 17, FakeElm ATMA 모니터 14, Sniffer 45, SniffGate 32 등),
  `app/replay.ps1` 실제 로그 17개 재생 **103 checks, 0 failed**.
- **실차 미검증**: Vgate iCar Pro 2S에서 `ATCRA7EX` 수용, ATMA 줄 형식, ATMA 종료 후 첫 요청 복귀, Bluetooth 대역폭. 다음 주행 로그로 확인 필요.
- **버전**: versionCode 13 / versionName 2.2, `Ui.VERSION = "2.2"`. APK SHA-256 `2FA3F337095CE7B93ADD64C81AB3E9EA44A5B7FA8E0F30B8C5F3366ED6A2D4A5`.

---

## 0h. v2.3 변경 (versionCode 14, 2026-12-28 UI 강화 효과)

가벼운 기본 화면은 그대로 두고, 설정에서 켤 때만 수치 기반 강조 효과를 그린다.

- **설정 위치**: `신호 확인 → 연결` 페이지에 `UI 강화 켜기/끄기` 단추를 추가했다(정차 중에만 누름). 기본은 꺼짐이며 `State.uiFx`(`state.properties`의 `uifx`)로 저장한다.
- **RPM 오름/내림(주행 화면 위 막대)**: 오르면 주황(`WARN`), 내리면 파랑(`VAC`), 3500 rpm부터 주황·4500 rpm부터 빨강(`ACCENT`)으로 바뀐다.
  막대 끝에 밝은 띠가 붙고 움직이는 동안 굵어지며, 높은 회전수에서는 1초 주기로 숨쉬듯 오르내린다. 내려갈 때는 옅은 파랑 잔상(`TRAIL`)이 남고 RPM 숫자도 같은 색으로 바뀐다.
- **DPF 화면**: 부스트 게이지는 0.8 bar부터 주황, 약 1.22 bar부터 빨강이며 음압은 파랑, 끝 띠와 잔상이 움직임을 보여 준다. DPF 잔량 막대는 15 g부터 주황, 24 g부터 빨강과 숨쉬는 끝 띠. 숫자(부스트)도 같은 색.
- **계산 분리**: `core/UiFx.java`가 오름/내림(`trend`), 빠르기(`rate`), 강조 정도(`rpmHeat`/`boostHeat`/`sootHeat`), 숨쉬기(`pulse`)를 계산하고 Ui가 색·굵기를 정한다. 꺼짐 상태의 그리기는 v2.2와 같다.
- **버전**: versionCode 14 / versionName 2.3, `Ui.VERSION = "2.3"`. CoreTest **589 checks, 0 failed**(UiFx 계산·State.uifx 저장 시험 21개 추가). APK SHA-256 `303048E8ABE10F9F6B0FE0AB75B7667F1072B6F2A03AF63B37EFA119B9DE1D8A`.

---

## 0i. v2.4 변경 (versionCode 15, 2026-12-28 4fps·디젤 기준·에코 강조·자동 화면)

- **화면 갱신 4fps**: `DashView.FRAME_MS`를 100ms(10fps)에서 250ms(4fps)로 바꿨다. 값은 0.25초 Core 틱과 0.3~0.9초 OBD 폴링으로 바뀌므로 10fps는 같은 화면을 반복해서 그리는 일이 많았다.
  막대의 부드러움은 `Ui`가 실제 경과 시간(dt)으로 지수 감쇠(시정수 144ms/786ms)해 4fps에서도 같은 속도로 움직이고, 오름/내림 판정은 0.1초 기준으로 환산한다. 터치·입력 반응은 기존처럼 즉시 `invalidate()`한다.
- **디젤 기준 조정**: RPM 강조 2500~4000 rpm(빨강 약 3500 rpm부터), DPF 잔량 강조 12~18 g(12 g부터 주황, 16 g부터 빨강, 18 g에서 최대).
  DPF 잔량 막대에 `재생 시도 16g` 기준선(16 g을 넘으면 재생 시도, 이례적으로 18 g)을 UI 강화일 때 표시한다.
  냉각수 정상 범위 85~95°C: UI 강화일 때 85 미만은 파랑, 96~104는 주황, 105 이상은 빨강 + 타일 테두리.
- **막대 끝 띠·잔상 색**: 고정 흰색/파랑이 아니라 막대 색을 따라간다(`UiFx.mix`: 끝 띠는 막대 색을 흰색 쪽으로 45%, 잔상은 배경 쪽으로 55%).
- **에코 화면 강조**: UI 강화일 때 현재 연비 값과 패널 테두리가 등급 색(평균 1.15배 이상 밝은 초록, 1배 이상 초록, 0.5배 이상 주황, 그 아래 빨강)으로 바뀐다.
  최근 2분 막대도 4등급 색으로 칠하고 막대 위 끝을 밝게, 마지막(지금) 막대는 숨쉬듯 밝게 표시한다. 범례도 4등급으로 바뀐다.
- **자동 화면**: 설정(`신호 확인 → 연결`)에 `자동 화면 켜기/끄기`를 추가했다(`State.autoShow`, `autoshow`로 저장).
  켜면 설정 페이지를 벗어나거나 10초 동안 조작이 없을 때 **주행 → DPF → 에코 → 타이어**를 5초마다 순환한다.
  자동 순환 중 사용자가 페이지를 고르면 즉시 그 페이지로 가고 자동 화면이 꺼진다(설정도 꺼짐으로 저장). 수정·숫자판 등이 열려 있는 동안에는 10초 유휴로 시작하지 않는다.
  규칙은 `core/AutoShow.java`로 분리해 PC에서 시험한다.
- **버전**: versionCode 15 / versionName 2.4, `Ui.VERSION = "2.4"`. CoreTest **659 checks, 0 failed**(UiFx 강조 기준·색 혼합·에코 등급·AutoShow 시험 추가). APK SHA-256 `67DCAD1788B1509D247232B3A5EE0041D232E1848B3AC3440345626F70D14E58`.

---

## 0j. v2.5 변경 (versionCode 16, 2026-12-28 자동 화면 시작 조건·RPM 기준·정비 페이지 삭제)

- **자동 화면 시작 조건 바로잡음**: 10초 대기는 **설정 페이지에서 자동 화면을 켠 뒤**에만 센다.
  켜고 10초 안에 다른 페이지로 이동하면 그 페이지부터, 10초가 지나면 주행부터 **주행 → DPF → 에코 → 타이어**를 5초마다 순환한다.
  v2.4의 "어디에 있든 10초 유휴면 시작"은 없앴다. 자동 화면이 켜진 채 설정 밖 페이지에서 시작하면(부팅·상태 복원) 곧바로 순환한다.
  순환 중 페이지를 고르면 즉시 그 페이지로 가고 자동 화면이 꺼진다(설정도 꺼짐 저장). 수정·숫자판이 열려 있으면 시작하지 않는다.
- **RPM 강조 기준**: 디젤에 맞춰 2200 rpm부터 주황, 약 3000 rpm(2980)부터 빨강, 강조 구간 2200~3500 rpm(`UiFx.RPM_HOT/RPM_TOP`, 빨강 기준 `UiFx.HOT_AT=.6`).
- **정비 페이지 삭제**: 하단 탭에서 `정비`를 빼고 5개 탭(주행·DPF·에코·타이어·배터리·신호 확인)으로 재배치했다(`TAB_W = {106,206,112,188,188}`).
  정비 목록·항목 수정·숫자판·탭 경고(`▲ 정비`) 등 관련 UI 코드를 삭제했다. 저장 파일의 정비 기록(`m.*`)과 `core/Maint.java`는 예전 설정과의 호환을 위해 남겨 둔다(화면에는 표시하지 않음).
- **버전**: versionCode 16 / versionName 2.5, `Ui.VERSION = "2.5"`. CoreTest **656 checks, 0 failed**. APK SHA-256 `869C2F3471E512E83BDFEDF3F8FFFF4F6F76D7045D9D6839B5443E9D5BDC6855`.

---

## 1. 무엇을 바꿨나 (요약)

### 배경

- 2018 스팅어(LGE koecn, Android 4.2.2) 내비의 `com.lge.ivi.server.Micom` 통로로는 M-CAN 계열
  `0x8610`(속도·엔진 동작), `0x84D6`(주행가능거리·누적거리), `0x84ED`(누적거리), `0x84D7`(변속 레버),
  `0x84D5`(외기온)만 온다.
- RPM·냉각수·부스트·연료분사·DPF·타이어·배터리 값이 담긴 엔진 CAN(`0x88xx`)은 오지 않는다.
  MICOM 펌웨어(`micom_5ck_mid.bin`, 02.04.21)의 `0x0723` 요청 핸들러는 빈 스텁이고 엔진 프레임 포워딩 비트를
  켜는 코드도 없다. 그래서 기존 "안 오는 신호 요청" 버튼은 동작할 수 없다.
- 다른 표준 5세대(i30 PD·벨로스터 N)는 HKMC D-Audio Plus(`hscand`/`hscan_mux`) 플랫폼이라 구조가 다르다.
- 대신 OBD-II 포트에 클래식 블루투스 ELM327 어댑터를 꽂고 **대시보드 앱이 내비 블루투스로 어댑터에 직접 붙어**
  읽기 전용 진단 요청(서비스 01, 22)을 보낸다. 다른 세션에서 Torque Pro로 실차 확인한
  `Stinger2018_D22_TorquePIDs.csv`의 24개 식과 표준 PID를 사용한다.

### 새 기능

1. **OBD 어댑터 연결 화면** (`신호 확인 → 연결 → OBD 어댑터`)
   - `주변 기기 찾기`: 블루투스를 켜고 `startDiscovery()`로 주변 기기를 찾는다.
   - **이미 페어링된 기기**(`getBondedDevices`)와 새로 찾은 기기를 `이름 + MAC 주소`로 함께 보여준다.
   - 브랜드마다 이름이 다르므로 이름으로 거르지 않는다. 사용자가 목록에서 고른 기기의 **MAC 주소만 저장**한다.
   - 고른 기기가 페어링되어 있지 않으면 `createBond()`(리플렉션)로 페어링을 시작한다.
     이 내비에는 PIN 입력창이 없어 앱이 `PAIRING_REQUEST` 방송에서 `setPin("1234")`을 자동으로 넣는다(다음 재시도는 `0000`).
     실패하면 화면의 `블루투스 설정` 버튼으로 순정 블루투스 설정을 열어서 페어링할 수 있다.
   - 연결에는 표준 SPP UUID(`00001101-0000-1000-8000-00805F9B34FB`)의 RFCOMM 소켓을 쓴다.
     일부 클론 어댑터는 채널 1만 받으므로 실패하면 `createRfcommSocket(1)`을 리플렉션으로 한 번 더 시도한다.
   - `선택 해제`: 저장한 MAC 주소를 지운다.
   - 상태 표시: `어댑터를 고르지 않음`, `시동을 켜면 연결합니다`, `연결 중…`, `연결됨 · <이름>`,
     `페어링 중…`, 오류 메시지.
2. **USB OBD 어댑터 연결 추가 (OBDLink EX 포함)**
   - USB OBD 어댑터(예: `USB OBD (FTDI)`)가 꽂혀 있으면 연결 화면 목록에 `USB` 표시로 바로 뜬다(블루투스 검색 필요 없음).
   - 앱이 `UsbManager`로 USB 권한을 요청하고, 허용하면 사용자 공간 USB-시리얼 드라이버로 직접 연다.
   - 지원 칩: **FTDI FT232 계열(OBDLink EX 포함: `0403:6001`, `0403:6049` 등)**, CH340/CH341, CP210x, PL2303, 표준 CDC ACM.
     OBDLink EX는 FTDI 칩을 쓰므로 공용 FTDI 드라이버로 커버된다. 먼저 115200 baud로 열고(OBDLink EX 설정), 실패하면 38400으로 한 번 더 시도한다.
   - 선택한 USB 장치는 `state.properties`의 `obdusb` 항목(`USB:VVVV:PPPP`)에 저장된다. 블루투스와 USB 중 하나만 활성화된다(하나를 고르면 다른 쪽은 지워짐).
   - `선택 해제`는 블루투스 MAC과 USB ID를 모두 지운다.
   - 주의: USB OBD를 쓰려면 내비 USB가 host 모드여야 한다. `ADB_ON` 카드로 부팅한 device 모드에서는 쓸 수 없고, CarPlay/USB 동글과 같은 USB 포트를 동시에 쓸 수 없다.
3. **연결과 폴링 규칙**
   - 저장한 MAC 주소는 `state.properties`의 `obd` 항목에 남고, 다음 시동 때 자동으로 다시 붙는다.
   - `0x8610` 상태 메시지의 `b2` 비트 1(`0x02`, IGN 켜짐)이 살아 있을 때만 연결하고 요청한다.
     시동이 꺼지거나 상태 신호가 2.5초 넘게 끊기면 소켓을 닫는다.
   - 요청은 `Poll`이 관리한다. 빠른 값(회전수·MAP·연료소모율·미션)은 바퀴마다 하나씩, 느린 값은 정해진 간격으로
     한 바퀴에 하나씩 끼운다. 답이 없는 요청은 점점 드물게 묻고, 차가 거절(부정 응답)한 요청은 그 연결 동안
     다시 묻지 않는다. 계속 답이 없으면 소켓을 끊고 다시 연결한다.
   - 읽기 요청만 보낸다. `Elm.allowed()`가 `AT...` 설정 명령과 서비스 `01`·`22`만 통과시킨다.
     `0x0128`(업데이트 모드), `0x0510`(CAN 핀 재설정) 같은 위험 명령은 보내지 않는다.
   - 연결 상태 변화와 연결/오류 줄은 신호 기록(`sig_*.csv`)에 `obd ...` 줄로 남는다.
4. **OBD 값과 기존 CAN/앱 계산 값의 관계**
   - 대부분 항목은 OBD 출처를 첫 번째(기본)로 두고, 예전 CAN 출처나 앱 계산 출처를 뒤에 남겼다.
   - 고른 출처의 답이 **아직 없거나 오래됐거나 값이 무효(센티널)면**(또는 앱 계산 값이 아직 없으면) 뒤의 출처를 그 출처의 처음 식으로 한 번 더 본다.
     그래서 OBD 어댑터가 없거나 1차 요청(예: `0169`)이 거절·무응답이면 2차 출처(`012C`/`012D`)가 쓰이고, `22ED27` 배터리 전압이 0xFF면 `0142`가 쓰이며,
     OBD가 없으면 예전처럼 내비 CAN 값(속도·레버·주행가능거리·누적거리·외기온)이 보인다. 사용자가 `사용 안 함`을 고르면 넘어가지 않는다.
   - 항목별 유효 시간(`Model.limit()`): OBD 요청은 폴링 주기가 길면 그보다 오래 유지한다(1분 주기 연료 75초, 30초 주기 DPF 60초).
   - 예전 저장 파일(format 1/2)은 format 3으로 올리면서, **확인 표시(`ok`)가 없고 손대지 않은 기본 출처**만
     새 OBD 기본 출처로 바꾼다. 사용자가 확인했거나 식을 고친 항목은 유지한다.
5. **값 표시·수정 화면**
   - 신호 확인 행에 `OBD 22E0F1`처럼 요청 이름과 응답 바이트 일부(선택한 자리 중심)를 보여준다.
   - 연결 페이지의 `안 오는 신호 요청` 버튼을 `OBD 어댑터` 버튼으로 바꾸고, 상태 줄에 OBD 어댑터 상태를 추가했다.
   - 수정 화면에서 OBD 출처는 요청 이름과 설명을 보여주고, 곱하기·더하기를 고칠 수 있다.
   - `READ` 표에 빅엔디언 2바이트(`BE16`), 3바이트(`BE24`), 위 4비트(`BIT4`)를 뒤에 추가했다.
     저장 파일의 `rd` 번호는 앞의 6개를 그대로 두고 6·7·8을 새로 썼다.
   - DPF 재생 표시는 OBD `22E0F1`의 DPF 온도(32번째 데이터 바이트)가 550°C 이상이면 재생 중으로 본다.
     (직접 재생 플래그 PID가 확인되지 않아 임시 추정이다.)
   - DPF 포집량·재생 후 주행거리·DPF 온도/차압·흡기온·EGR·EGR 오차·타이어 온도·배터리 용량도 이제 주행 기록 CSV의
     열로 내보낸다. CSV 열은 기존 31개 값 + 새로 포함된 10개 = 41개 값(전체 49열)이 된다.
     EGR 오차 항목(`egerr`)이 늘어나 신호 확인 화면 줄 간격을 52px로 줄였다(DPF 그룹 9개 항목).

---

## 2. OBD 요청표

모든 요청은 11비트 CAN 500 kbps(`ATSP6`), 헤더는 `ATSH`로 지정한다.
`key`는 `Model.frames`에서 쓰는 가짜 번호다(서비스 01: `0x10000|PID`, 서비스 22: `0x220000|DID`).

| 요청 | 헤더 | 주기 | 쓰는 값과 식(응답에서 서비스·번호를 뺀 데이터 기준) |
|---|---|---|---|
| `010C` | 7E0 | 빠름 | 회전수 = BE16(b0..b1) × 0.25 |
| `0105` | 7E0 | 10초 | 냉각수 = b0 − 40 (v2.0에서 10초) |
| `010B` | 7E0 | 빠름 | 흡기 매니폴드 절대압 = b0 kPa. 부스트 = (b0×10 − 대기압hPa) ÷ 1000 bar |
| `015E` | 7E0 | 빠름 | 연료소모율 = BE16(b0..b1) × 0.05 L/h |
| `0110` | 7E0 | 빠름 | 공기량(MAF) = BE16(b0..b1) × 0.01 g/s (v1.8부터 빠른 순환) |
| `0133` | 7E0 | 60초 | 대기압 = b0 kPa × 10 = hPa (v1.7, 부스트 계산용 기본 출처, v2.0에서 60초) |
| `2201A0` | 7E1 | 3초(느림) | 미션오일 = b13 − 40 °C, 기어단수 = b21, 레버 = b20(P=11,R=10,N=9,D=8, 12·16→D), 락업 = (b22>>4)&1. v1.9부터 느린 요청 |
| `22ED94` | 7E0 | 60초 | DPF 포집량 = b7 × 0.38824 g (v1.9에서 60초) |
| `22E0F1` | 7E0 | 빠름 | DPF 온도 = b32 × 4.70588 + 99 °C, DPF 차압 = max(0, b31 × 4.31373 − 100) hPa, 흡기온 = b20 × 0.784314 − 50 °C. v1.8부터 빠른 순환(약 1.1초) |
| `22ED03` | 7E0 | 2분 | 재생 후 주행거리 = BE24(b45..b47) × 0.256 km, 차압(다른 식) = b36 × 4.31373 hPa (v1.9에서 2분) |
| `22ED27` | 7E0 | 30초 | 배터리 전류 = b6×0.1 A, 전압 = b7×0.05+6 V, 온도 = b8×0.5−40 °C, 잔량 = b9 %, 수명 = b10 %, 용량 = b20 Ah. b6~b8 등 raw 255(0xFF)는 값 없음 |
| `0142` | 7E0 | 30초 | 제어기 전압 = BE16(b0..b1) × 0.001 V. `22ED27` 전압이 무효일 때 대체 |
| `22C00B` | 7A0 | 30초 | 타이어 압력 = b4/b8/b12/b16 × 0.199098 psi, 온도 = b5/b9/b13/b17 − 50 °C. raw 0/255는 값 없음(화면 `연결 중`). v2.0에서 30초 |
| `22B002` | 7C6 | 60초 | 연료잔량 = b4 × 0.5 L. 주행 중에는 최근 5표본 중앙값·표본당 2L 제한, 정차 중에는 그대로 |
| `22ED01` | 7E0 | 60초 | 대기압 = b9 × 1.372549 kPa = b9 × 13.72549 hPa. v1.7부터 `0133` 다음 대체 출처, v2.0에서 60초 |

- `items`의 OBD 출처는 모두 `Stinger2018_D22_TorquePIDs.csv`의 실차 확인 식(또는 위 표준 PID)을 그대로 옮겼다.
- **타이어 온도 바퀴 순서 수정**: CSV에는 3번 온도가 `R`, 4번이 `N`으로 적혀 있었는데, 22C00B의 4바이트 기록이
  `[압력, 온도, ?, 상태]` 순서이므로 3번 온도는 `N`(b13), 4번 온도는 `R`(b17)이 맞다. `Items.java`는 이 짝으로 바꿨다.
- DPF 차압은 기본이 `22E0F1`의 AF 식이고, 수정 화면에서 `22ED03`의 AK 식으로 바꿀 수 있다.
- v1.6에서 EGR(`0169`/`012C`/`012D`)과 OBD 속도 대체(`010D`) 요청은 삭제했다. EGR은 `0169`가 1바이트 `00`만 주고 `012C`/`012D` 계산값도 믿기 어려워 항목·화면·CSV에서 뺐다.
- 배터리 용량·DPF 온도·차압·EGR·EGR 오차·타이어 온도는 예전에 "차에 물어봐야 나오는 값 · 이 버전에는 없음"이었으나
  이제 OBD 출처가 있다.

---

## 3. 바꾼 파일 목록

### 새 파일

- `app/assets/stinger_badge.png`
  - 사용자가 준 스팅어 엠블럼 이미지(210×210). DPF 값이 아직 없을 때 플로팅 아이콘으로 쓴다. `DpfWindow`가 `assets.open("stinger_badge.png")`로 읽고 원형으로 잘라 그린다.
- `app/src/com/stinger/dashboard/UsbGrant.java`
  - 루트 부팅 훅이 `app_process`로 띄우는 보조 프로세스. 이 내비의 `UsbService`는 USB 권한 창으로 `com.android.systemui/.usb.UsbPermissionActivity`를 띄우게 되어 있지만,
    실제로 도는 것은 `com.android.ivisystemui`(IviSystemUI)라 권한 창이 뜨지 않는다. 그래서 root(uid 0)로 2초마다 `IUsbManager.getDeviceList()`를 읽어
    지원 USB-시리얼(OBD) 장치의 권한을 대시보드 앱 UID에 `grantDevicePermission()`으로 부여한다.
  - `build/stinger_hook_v2.sh`와 SD카드의 `stinger_hook.sh`에 `usb_grant_loop`를 추가해 부팅 시 이 프로세스를 백그라운드로 띄운다.
  - v1.5: `/data/local/stinger/usb_grant.log`에 시작·장치·권한 부여 결과·예외를 기록한다. 2026-12-28 로그에서는 아직 권한 부여 성공이 확인되지 않았다.
- `app/src/com/stinger/dashboard/UsbSerial.java`
  - Android 4.2.2에 커널 시리얼 드라이버가 없어 `UsbManager`/`UsbDeviceConnection`으로 직접 제어하는 최소 USB-시리얼 드라이버.
  - 칩 판별(`typeOf`), 이름/ID(`nameOf`, `idOf`), 공통 read/write/close, 8N1 설정.
  - CH340/CH341: 초기화 시퀀스와 baud 계산식. CP210x: UART enable/line coding/baud/flow control. PL2303: 디스크립터로 타입 판별·black magic·line request. FTDI: reset/modem control/flow control/baud(서브디비전 포함)/데이터 포맷, 읽을 때 패킷마다 붙는 2바이트 상태 헤더 제거. CDC ACM: line coding·DTR/RTS.
  - FTDI PID `0403:6001/6010/6011/6014/6015/6049` 포함(OBDLink EX의 FT232R/FT232RN 계열 포함).
- `app/src/com/stinger/dashboard/core/Obd.java`
  - 읽기 전용 OBD 요청표(`ALL`), 요청 키 상수, `Req(key, hdr, sid, id, cmd, fast, every)`, `fast()`, `has/get/cmd`.
  - 요청 순서와 주기, `H_ECM/H_TCU/H_TPMS/H_CLU` 헤더 상수.
- `app/src/com/stinger/dashboard/ObdLink.java`
  - 블루투스(classic SPP ELM327)와 USB(ELM327 USB 시리얼)를 함께 다루는 연결 스레드.
  - 블루투스 페어링: `createBond()` 전에 `cancelDiscovery()`를 부르고(검색 중에는 페어링 요청이 실패),
    실패하면 12초마다 다시 요청한다. 같은 기기를 화면에서 다시 누르면 `retry()`로 즉시 재시도한다.
  - **이 내비에는 PIN 입력창이 없다**(LGE 팝업은 자체 인증번호 0000을 보여 주며 상대 기기가 수락하기를 기다리는 폰 등록용 화면이다).
    그래서 앱이 `PAIRING_REQUEST` 방송을 직접 받아 `BluetoothDevice.setPin("1234")`(다음 재시도는 `0000`)을 호출해 PIN을 자동으로 넣는다.
    가능하면 `abortBroadcast()`로 LGE의 0000 팝업이 뜨지 않게 한다.
  - USB: `devices()`에 `UsbManager.getDeviceList()`의 지원 장치를 `USB OBD (칩) VVVV:PPPP`로 추가(USB 먼저 정렬),
    `UsbManager.requestPermission`도 호출하지만, 이 내비는 시스템 USB 권한 창이 뜨지 않는다(아래 `UsbGrant` 참고).
    같은 USB 기기를 다시 누르면 권한을 바로 다시 요청한다.
  - `UsbPipe`로 `UsbSerial`을 `Elm.Pipe`에 맞춰 연결. USB/블루투스 중 선택된 하나만 유지하고 나머지는 닫음.
  - 내비 블루투스로 ELM327에 붙는 연결 스레드. `Elm.Pipe` 구현(비동기 `available()` 읽기로 제한 시간 준수).
  - 블루투스 방송 수신(`ACTION_FOUND`, `ACTION_DISCOVERY_FINISHED`, `ACTION_STATE_CHANGED`, `ACTION_BOND_STATE_CHANGED`).
  - `devices()`(페어링+검색 목록, 페어링 먼저 정렬), `startDiscovery()`, `sync(mac, on, want)`, `status()`, `discovering()`.
  - `createBond()` 리플렉션, SPP 소켓 + 채널 1 리플렉션 재시도, 재연결, `Poll`/`Elm` 구동, 결과를 메인 스레드로 전달.
- `README.md` (이 문서)

### 바꾼 파일

- `app/src/com/stinger/dashboard/core/Src.java`
  - `OBD=4` 출처 형식 추가, `obd()/obdGauge()/obdFixed()` 팩토리, 출처별 레버 매핑(`map(...)`).
  - `BE16=6, BE24=7, BIT4=8` 읽기 방식과 `READ` 이름을 뒤에 추가, `width(rd)` 추가.
  - `F_REGEN_TEMP=9` 고정 식 추가.
- `app/src/com/stinger/dashboard/core/Items.java`
  - OBD 출처를 기본으로 추가(위 표), 기존 CAN/앱 계산 출처는 뒤에 유지.
  - `left`(연료잔량)에 `22B002`, `km`에 `22ED03`, `regen`에 `22E0F1` 온도 추정, `egr/cmd`에 `0169`, `bc`에 `22ED27`,
    타이어 온도 `tt*`에 `22C00B` 추가. DIAG 전용 출처는 남기지 않음.
  - `egerr`(EGR 오차) 항목 추가: `0169` b3(1차), `012D` b0(2차). `cmd`에 `012C` b0 대체 출처 추가,
    `egr` 실제에 `012C`/`012D`로 계산하는 APP 출처 추가.
  - 타이어 3·4번 온도 자리 짝 수정(위 표 참고).
- `app/src/com/stinger/dashboard/core/Cfg.java`
  - `fromSrc(Item, Src)`, `Cfg.use()`가 출처의 레버 매핑도 기본값으로 되돌림.
  - `load()`가 OBD 출처의 `at`을 0~63까지 허용(긴 멀티프레임 응답용), 읽기 폭에 맞춰 CAN `at` 최대값 조정.
- `app/src/com/stinger/dashboard/core/Model.java`
  - 저장 형식을 `format=3`으로 변경. 예전 형식이면 확인 안 된 기본 출처를 새 기본 출처로 `migrate()`하고 저장 표시.
  - `read()`에 `BE16/BE24/BIT4`와 길이 검사 추가.
  - `calc()`을 `calcOne()` + 다음 출처 자동 시도로 분리. 고른 출처의 프레임이 없거나 오래됐으면 다른 출처를 그 출처의
    기본 식으로 계산.
  - `app()`에 `A_EGR_ACT`(목표×(1+오차/100)) 추가.
  - `fixed()`에 `F_REGEN_TEMP`(DPF 온도 ≥550°C → 1), OBD 타이어 255 값 없음 처리, OBD 레버의 스포츠/E 모드 → D 처리.
  - `frame()`의 흐름·속도·거리 누적이 고른 출처가 아닌 다른 출처(CAN 대체) 프레임도 받도록 `uses()`/`cfgFor()` 수정.
    흐름 원본값은 고른 출처의 곱하기 기준으로 환산해 저장해 `used()` 재계산과 일관되게 함.
- `app/src/com/stinger/dashboard/core/State.java`
  - `obdMac`, `obdUsb` 필드 추가, `state.properties`의 `obd`·`obdusb` 항목으로 저장·검증.
- `app/src/com/stinger/dashboard/core/Elm.java`
  - 기존 구현을 그대로 쓰며 `ATCRA`를 필수(`must`)에서 선택(`ok`)으로 바꿔 이 명령을 모르는 어댑터도 붙게 함.
- `app/src/com/stinger/dashboard/Core.java`
  - `ObdLink` 생성·시작, `ObdLink.Sink` 구현(`onObd` → `model.frame(r.key,...)`, `onObdLine` → 신호 기록).
  - 매 tick(0.25초) `obd.sync(model.s.obdMac, model.s.obdUsb, ignition(), wantObd())`.
  - `ignition()`: `0x8610`의 b2 비트 1. `wantObd()`: 현재 설정이 쓰는 OBD 요청 키 집합.
  - `noEngineSignal()`이 OBD 회전수가 이미 있으면 false가 되게 수정.
- `app/src/com/stinger/dashboard/Ui.java`
  - `VERSION = "1.4"`, `NO_ENGINE` 문구를 OBD 안내로 변경.
  - `obdView` 화면 추가(목록·검색·선택·선택 해제·블루투스 설정), `obdPage()` 레이아웃.
  - OBD 목록에 USB 장치(`USB` 태그)와 블루투스 기기를 함께 표시, USB를 고르면 MAC 대신 `obdUsb` 저장.
  - 연결 페이지: `안 오는 신호 요청` → `OBD 어댑터` 버튼, 상태 7줄에 OBD 상태 추가.
  - 신호 확인 행: `OBD 22E0F1` 이름과 자리 중심 6바이트 표시. DPF 그룹이 9개 항목이 되어 줄 높이 52px·간격 55px로 조정.
  - DPF 화면 EGR 오차를 실제−목표 차이 대신 `egerr` 항목(0169 D / 012D)으로 표시(단위 %).
  - 수정 화면의 자리 최대값을 읽기 폭/OBD에 맞게 조정, OBD 출처는 설명을 보여주고 곱하기·더하기만 편집.
  - 수정 미리보기에서 다른 출처로 대체된 값은 "받은 값 없음"으로 표시.
  - 연결 페이지의 `기록 복사` 버튼 아래에 SD카드 복사 상태(`SD 기록됨 HH:mm`, `SD 기록 HH:mm · 새 기록 대기`, `SD 기록 없음 · 복사 대기`, `SD 복사 파일 없음`)를 표시.
- `app/src/com/stinger/dashboard/Recorder.java`
  - 5초마다 SD카드(`/storage/sdcard1`)의 `StingerDash` 폴더를 읽어 최근 CSV의 시각과 내비 쪽 파일보다 작은(복사 대기 중인) 파일이 있는지 확인하는 `sdState()`/`sdCheck()` 추가. 앱은 SD카드를 읽기만 한다.
- `app/src/com/stinger/dashboard/DpfWindow.java`
  - 대시보드가 앞에 없을 때는 DPF 값(`soot`/`km`/`dt`/`dp`)이 하나도 없으면 72×72 스팅어 엠블럼 아이콘만 띄우고, 누르면 대시보드로 돌아온다(끌어서 위치 이동 가능).
  - DPF 값이 하나라도 들어오면 지금처럼 184×72 DPF 창으로 바뀌어 잔량·재생 후 주행을 표시한다. 두 모드 모두 대시보드가 앞에 있으면 숨는다.
- `app/AndroidManifest.xml`
  - `BLUETOOTH`, `BLUETOOTH_ADMIN` 권한과 `android.hardware.usb.host`(required=false) 기능 추가.
- `app/build.ps1`
  - `$code = 5`, `$name = '1.4'`.
- `app/test/CoreTest.java`
  - 바뀐 기본 출처(부스트 대체 출처 인덱스, CSV 열 수 8+40, soot 기본 곱하기 0.38824, left 복원 비교) 기대값 수정.
  - `obd()` 시험: 모든 OBD 요청의 값·식·단위·레버 매핑·재생 온도 추정·대체 출처.
  - `elm()` 시험: 단일/멀티프레임 파싱, 부정 응답, `Poll`의 빠른/느린 주기와 거절 처리.
  - EGR `0169` D(오차율), `012C`/`012D` 대체 출처와 `목표×(1+오차/100)` 실제 EGR 계산 시험.
  - v1.4 시점: **418 checks, 0 failed** (v1.5에서 442 checks로 늘어남).

### 바꾸지 않은 것

- v1.4에서 `DriveLog.java`, `Drive.java`, `Recorder.java`, `CanLink.java`는 손대지 않았다.
  (CSV 열은 `Items.java`의 변경 때문에 자동으로 늘어난다.)
- `stinger-dashboard/UI_PLAN.md`: 사용자 요청대로 그대로 둔다.
- `LOG_COPY`: 빈 파일 그대로.
- v1.5에서 바꾼 SD카드 파일: `sd-card/stinger_log.sh`(sig 로그 매 회차 복사, `usb_grant.log` 복사), `build/stinger_hook_v2.sh`·`sd-card/stinger_hook.sh`(USB 도우미 로그, 환경 변수).

---

## 4. 빌드 결과

- 명령: `powershell -ExecutionPolicy Bypass -File app\build.ps1`
- CoreTest: **450 checks, 0 failed**
- APK: `stinger-dashboard/dashboard.apk` (= `app/out/dashboard.apk`)
- 버전: versionCode 12, versionName 2.1, 서명 키 기존 `app/signing/dashboard.keystore` 그대로
- SHA-256: `F86620B9115FBEFF58478FABB6C416FB0B0FF26C34AE96E01F3339C038F9019A`
- SD카드(`E:\`)에 `dashboard.apk`를 복사했다(`stinger_hook.sh`, `stinger_log.sh`는 v1.5와 동일).
- 참고: `pctest.ps1`(PC 화면 시험)은 Android 블루투스 스텁과 새 OBD 화면 기대값을 아직 맞추지 않아
  이번 빌드에서도 돌리지 않았다. `build.ps1`은 CoreTest와 APK 빌드만 한다.

---

## 5. 실차에서 확인할 것 / 남은 제약

- **블루투스는 2026-12-28 실차에서 페어링·연결·값 수신이 확인됐다**(17:57:54 `Android-Vlink`/`ELM327 v2.3`, 18:13:15–18:27:28 주행에서 주요 값 99% 이상).
  클래식 SPP를 지원하는 ELM327이어야 한다. Android 4.2.2라 BLE 전용 어댑터는 안 되고, 내비 Wi-Fi가 꺼져 있어 Wi-Fi 어댑터도 대상이 아니다.
- **USB는 아직 실차 연결 성공 전**이다. 2026-12-28 로그에는 `연결됨 · USB…`가 없고 권한 요청 메시지만 반복됐다.
  FTDI(OBDLink EX 포함)·CH340/CH341·CP210x·PL2303·CDC ACM을 지원하려고 구현했지만, 실제 동작 여부와 `UsbGrant` 동작은 다음 테스트에서
  `obd usb list …`, `usb_grant.log`, `hook.log`로 확인해야 한다. USB OBD를 쓰는 동안에는 CarPlay/USB 동글을 같은 포트에 꼽을 수 없고,
  `ADB_ON`이 있는 device 모드 부팅도 안 된다(host 모드로 부팅). `ANDROID_ROOT=/system`, `ANDROID_DATA=/data` 환경은 훅에서 명시한다.
- 순정 블루투스 설정은 폰이 내비의 `stinger`/`0000`을 검색해 등록하는 방식이라 OBD 어댑터를 거기서 고를 수 없다.
  이 내비에는 PIN 입력창이 없고, LGE 팝업은 자체 인증번호 0000을 보여 주는 폰 등록용 화면이다. 앱이 `PAIRING_REQUEST`에서
  `setPin("1234")`을 먼저 호출(다음 재시도 `0000`)하므로 PIN 팝업을 기다리지 않는다.
  LGE 펌웨어는 **CarPlay·Android Auto·MirrorLink·CarLife가 연결 중이거나 주행 잠금/발렛 모드이면 페어링 요청을 취소**하므로,
  페어링할 때는 CarPlay 동글을 빼거나 연결을 끊고 정차 상태에서 한다.
  시동 ON 직후 첫 연결은 어댑터 부팅을 기다려 5초 뒤 시작한다.
- USB 권한 창은 이 내비에서 뜨지 않는다(펌웨어의 `UsbService`가 존재하지 않는 `com.android.systemui` 쪽 Activity를 띄우도록 되어 있음).
  SD카드의 `stinger_hook.sh`가 부팅 시 root 보조 프로세스(`UsbGrant`)를 띄워 권한을 부여한다.
  2차 로그의 `usb_grant.log`에서 `NoSuchMethodException: getDeviceList []`를 확인해, v1.6에서 이 내비의 `IUsbManager.getDeviceList(Bundle)`을 쓰도록 고쳤다.
  **v1.6 실차에서 `usb_grant.log`의 `usb service ok getDeviceList(Bundle)`·`0403:6015=granted`와 `obd usb list 0403:6015:ok`를 아직 확인해야 한다.**
  USB OBD를 쓰려면 수정된 `stinger_hook.sh`와 v1.6 APK가 SD카드에 있어야 하고 재부팅해야 한다.
- v1.5부터 연결 직후 표준 PID 지원 비트맵(`0100/0120/0140/0160`)과 명령별 첫 응답 원문을 `sig_*.csv`에 남긴다.
  2차 로그에서 표준 PID는 모두 지원으로 나왔고 `22ECD0`은 `REFUSED 31`이었다. `010B`(부스트)는 v1.5 `Poll` 순번 문제로 거의 요청되지 않았으나 v1.6에서 순번을 고쳐 다시 묻는다.
- `22ED27`의 전압·전류·온도는 raw 0xFF(무효)로 확인돼 숨기고, 전압은 `0142`로 14.3~14.52V가 표시됐다. 잔량/수명/용량(55%/93%/90Ah)은 유지한다.
- TPMS는 시동 직후 1~2.5분 동안 raw 0이 오므로 값이 없을 때 화면에 `연결 중`을 표시한다. 연료 잔량은 1분 폴링+중앙값/2L 제한으로 거른다.
- DPF 차압은 음수를 0으로 보정했다. 영점이 실제와 다를 수 있어 엔진 OFF·시동 ON 상태 기준 재보정이 필요하다.
- DPF 재생 표시는 `22E0F1` DPF 온도 550°C 이상이라는 추정이다(v1.6에서 DPF 요청을 1초 우선 폴링, 마지노선 2초). 실제 재생 플래그 PID가 확인되면 바꾼다.
  2026-12-28 주행의 최고 DPF 온도는 264°C여서 재생 동작은 아직 실차 검증하지 못했다.
- EGR 항목은 v1.6에서 삭제했다(`0169`가 1바이트 `00`만 응답, `012C`/`012D` 계산값도 신뢰 불가).
- `22ED03`의 재생 후 주행거리 식은 CSV의 `(((AT*65535)+AU*256)+AV)*0.256`을 그대로 옮겼다.
  실차 OBDb 샘플과는 0.2 km 안팎 차이가 날 수 있어 Torque 값과 비교가 필요하다.
- `stinger_log.sh`는 이제 매 회차 `sig_*.csv`도 증분 복사한다. 이전 로그(`sig_181300.csv`가 23줄에서 끊김)처럼 주행 중 연결 로그가 빠지지 않는다.
- Torque Pro 등 다른 OBD 앱과 같은 어댑터를 동시에 쓰면 응답이 섞인다. 한쪽만 쓴다.
- 내비의 CAN만으로 엔진 값을 받는 방법은 이 유닛에서 불가능하다(0x88xx 미전송, `0x0723` 무시).
  `0x0128`, `0x0510` 같은 위험 명령은 보내지 않는다.
