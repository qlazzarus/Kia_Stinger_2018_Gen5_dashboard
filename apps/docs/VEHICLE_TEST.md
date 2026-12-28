# 실차 로그 검증 결과 (2026-12-28)

대상: 2018 Kia Stinger 2.2 디젤, LGE `koecn` 5세대 내비 (Android 4.2.2)
앱: v2.3 (versionCode 14) · 블루투스 Vgate iCar Pro 2S / USB OBDLink EX (1·2장 실차 데이터는 v2.0 로그 기준)

> 차량 주행 로그 원본(CSV, `sig_*.csv`, `hook.log`, `usb_grant.log`)은 저장소에 포함하지 않습니다.
> 아래는 로그에서 확인한 사실과 남은 과제만 정리한 것입니다.

## 1. 연결

- **블루투스**: 17:57:38 `PAIRING_REQUEST`에서 `setPin("1234")` 자동 입력 → 17:57:54 `연결됨 · Android-Vlink` (`ELM327 v2.3`).
  이후 재시동 뒤에도 자동 연결 확인.
- **USB**: v1.5의 `UsbGrant`가 `NoSuchMethodException: getDeviceList []`로 매번 종료되던 원인을 확인.
  이 내비(LGE)의 `IUsbManager`는 AOSP 4.2의 `getDeviceList()`가 아니라 `getDeviceList(out Bundle)`이었음.
  v1.6에서 `getDeviceList(Bundle)`을 쓰도록 고친 뒤:
  - `usb_grant.log`: `usb service ok getDeviceList(Bundle)` → `0403:6015=granted`
  - 앱: `obd usb list 0403:6015:ok` → `연결됨 · USB OBD (FTDI)` (`ELM327 v1.4b`)
- USB 응답시간이 블루투스보다 약 2~3배 빠름:

| 요청 | 블루투스 | USB |
|---|---|---|
| `22E0F1` DPF 온도·차압 | 137~173ms | 57~70ms |
| `010C` RPM | 80~106ms | 50~94ms |
| `015E` 소모량 | 105ms | 48~55ms |
| `22ED27` 배터리 | 140~169ms | 75~79ms |
| `22C00B` TPMS | 170~187ms | 131~144ms |
| `2201A0` 미션 | 230~233ms | 163~189ms |

## 2. USB 장시간 주행 데이터 (37분 · 16.08km, `drive_194312`)

| 항목 | 채움/전체 | 값 범위·특징 |
|---|---|---|
| 부스트 (`010B−0133`) | 1014/1122 | −0.44 ~ 1.53 bar, 86가지 값 |
| MAF (`0110`) | 1080/1122 | 0 ~ 170.3 g/s, 561가지 값 |
| DPF 온도 | 1080/1122 | 108 ~ 372°C, 57가지 값 |
| DPF 차압 | 1103/1122 | 0 ~ 163 hPa (음수 보정 후) |
| DPF 잔량 | 1068/1122 | 5.05 → 7.76 g (장시간 누적) |
| DPF 재생 후 주행 | 1098/1122 | 33.28 → 48.90 km |
| 배터리 전압 | 1058/1122 | 14.16 ~ 14.60 V (`0142` 대체) |
| 공기압 | 968~983/1122 | 33.4 ~ 36.4 psi |

- 빠진 구간은 대부분 `19:44:06` USB 장치 이탈(30초) → `CAN ERROR` 재시도(약 86초)와 시동 끔 뒤 꼬리 60초.
- 21분·8분 주행에서도 체결 중 채움률 99% 수준.
- DPF 재생(≥550°C)은 이번 최고 372°C로는 발생하지 않아 아직 실차 검증 전.

## 3. v2.1 반영 (2026-12-28)
- USB/CAN ERROR 백오프·로그 억제, BUS 시 probe 즉시 중단
- `22ECD0/22E003/22E021` probe 제거(2018에서 모두 REFUSED 31)
- 연료 잔량 필터 강화(정차 중에도 중앙값·표본당 0.5L, 5분 공백 후 기준 재설정)
- DTE 0 꼬리값 무효 처리, 부스트 게이지 눈금 −0.8~+1.6 bar
- 1번(다른 진단기 응답 혼입 시 `Elm.parse` 보강)은 v2.2에서 반영(아래 3-1장)

## 3-1. v2.2 반영 (2026-12-28, 다른 OBD 진단기 공존)

- **PC 시험 완료**: CoreTest 568 checks, 0 failed. 실제 로그 17개 재생(`app/replay.ps1`) 103 checks, 0 failed
  (`Elm.parse` 상태 428/428, 응답 바이트 94/94, Model 값 77/77, Sniffer 111메시지 중 다른 진단기 9개, foreign 표시 15줄)
- 구현: 응답 혼입 감지(`Elm.parse` `Reply.foreign`) → 능동 폴링 중단 → ATMA 엿듣기(`ATCRA7EX` 필터) → `Model` 갱신,
  다른 OBD 통신 10초 끊기면 능동 요청 1회 재시도(연속 충돌 시 20→40→60초). 상세 [`DOUBLE_OBD.md`](DOUBLE_OBD.md)
- **실차 미검증**: Vgate iCar Pro 2S에서 `ATCRA7EX` 수용 여부, ATMA 줄 형식, ATMA 종료 후 첫 요청 복귀, Bluetooth 대역폭.
  다음 주행 `sig_*.csv`에서 `obd ▲ 다른 OBD 응답 감지 → 엿듣기(ATMA)`, `연결됨 · 엿듣는 중(ATMA 7EX)`, `obd sniff …`,
  `obd 엿듣기 끝(N개 응답) → 능동 재시도` 줄로 확인 필요.

## 3-2. v2.3 반영 (2026-12-28, UI 강화 효과)

- 설정(`신호 확인 → 연결`)에 `UI 강화` 켜기/끄기 추가(기본 꺼짐, `State.uiFx` 저장). 켜면 RPM 오름/내림·고회전과 부스트·DPF 잔량 바·숫자가 수치에 따라 색과 끝 띠·잔상으로 강조된다.
- CoreTest 589 checks, 0 failed. PC 렌더(임시 하네스, 800×425)로 주행 상승/하강/고회전·DPF·연결 화면 배치와 꺼짐 화면 동일성을 확인했다.
- **실차 미검증**: 실제 내비 화면에서 효과의 밝기·속도(10fps) 체감 확인 필요.

## 3-3. 아래는 v2.0 로그에서 남은 문제 (참고)


1. **다른 진단기 응답 혼입**: `obd rx` 원문에 앱이 보내지 않는 요청(`0104`, `22ED29`, `22ED05`)의 응답이 섞이고,
   멀티프레임 응답이 잘려 `2201A0 NONE`·`22ED03 NONE`·`22ED27 NONE`이 발생.
   같은 OBD 버스에 폰 앱/블루투스 어댑터 등 다른 진단기가 동시에 요청 중인지 확인 필요(어댑터 하나만 사용).
   앱 쪽에서도 `Elm.parse`가 다른 요청의 응답을 무시하도록 보강 예정.
2. **USB 이탈/재연결**: `19:44:06` USB가 30초 사라졌다가 재연결 후 `CAN ERROR`가 86초 지속, 같은 로그 427줄 기록.
   재시도 백오프·로그 억제·CAN ERROR 시 probe 생략 필요. 케이블/포트 접촉도 확인.
3. **OBDb 확장 DID 미지원**: `22ECD0`, `22E003`, `22E021` 모두 `REFUSED 31` → 다음 빌드에서 probe 제거.
4. **연료 잔량 출렁임**: 19.5 → 26 L까지 14회 변동(실제 소모 1.12 L, DTE 286→266). 주행 중 변화 제한을 더 줄이거나
   소모량 적산과 섞는 필터 검토.
5. **ETC**: 시동 끈 꼬리에서 주행가능거리(DTE)가 0으로 떨어지는 CAN 값 정리.

## 4. 재현 방법

1. SD카드에 `apps/dashboard.apk`(또는 빌드본)와 `rom/build/stinger_hook_v2.sh`를 `stinger_hook.sh`로 복사
2. USB OBD는 `ADB_ON` 없이 부팅, OBDLink EX만 직결(통합 USB 허브/다른 진단기 제거)
3. 주행 후 SD카드 `StingerDash/log/sig_*.csv`에서 `obd usb list`, `obd rx`, `obd probe` 줄 확인
