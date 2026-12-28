# 주행 기록을 SD카드로 옮기기

앱은 SD카드에 직접 쓸 수 없어서, 부팅할 때 관리자 권한으로 도는 스크립트가 대신 옮깁니다.
`changebootpart.sh`에 부팅 훅이 들어 있는 ROM(Stinger_SD_build_V1)이 필요합니다.

## 넣는 법

아래 3개를 SD카드 맨 위 폴더(지도 `DATA` 폴더가 있는 곳)에 복사하고 내비를 다시 켭니다.

| 파일 | 하는 일 |
|---|---|
| `stinger_hook.sh` | 부팅할 때 도는 스크립트. 저장소 [`../../rom/build/stinger_hook_v2.sh`](../../rom/build/stinger_hook_v2.sh)를 이 이름으로 복사합니다. V1의 ADB 기능에 더해 기록 복사 시작, 대시보드 APK 자동 설치·실행, USB OBD 권한 도우미(`usb_grant_loop`, 로그는 `hook.log`와 `usb_grant.log`)가 들어 있습니다 |
| `stinger_log.sh` | 기록을 SD카드로 옮깁니다. 주행 기록·신호 로그(`sig_*.csv`)를 2분마다 늘어난 부분만 복사합니다 |
| `LOG_COPY` | 빈 파일. 이 파일이 있을 때만 옮깁니다. 지우면 멈춥니다 |

이미 다른 `stinger_hook.sh`를 쓰고 있으면 바꾸지 말고, 그 파일의 `SD=/storage/sdcard1` 아래에 이 줄만 넣습니다.

```sh
if [ -f $SD/stinger_log.sh ]; then /system/bin/sh $SD/stinger_log.sh & fi
```

줄바꿈은 LF여야 합니다. 윈도우 메모장에서 고치지 마세요.

## 쌓이는 곳

- `StingerDash/2026-12/drive_날짜_시각.csv`: 주행 기록. 달마다 폴더가 나뉘고, 5분 넘게 쉬면 새 파일이 됩니다
- `StingerDash/log/`: 신호 원본(`sig_*.csv`), 오류 기록, 스크립트 기록(`hook.log`, `usb_grant.log`, `copy.log`).
  `sig_*.csv`는 이제 매 회차 늘어난 부분을 복사하고, `hook.log`·`usb_grant.log`는 부팅 뒤 첫 회차에 복사합니다

## SD카드 보호

- 새 기록이 있을 때만 2분에 한 번, 늘어난 부분만 씁니다
- 쓰는 순간에만 쓰기 가능으로 바꾸고 바로 읽기 전용으로 되돌립니다
- 남은 자리가 1GB보다 적으면 쓰지 않습니다
- 지도 파일은 건드리지 않습니다

## 앱 변경 기록

- 2026-12-28 v1.4: OBD 어댑터(블루투스 ELM327 및 USB OBDLink EX/FTDI 등) 연결 화면과 직접 읽기 기능을 추가했습니다.
  이 내비에는 PIN 입력창이 없어 앱이 PIN(1234→0000)을 자동 입력하고, USB 권한 창도 동작하지 않아 root 부팅 훅이 `UsbGrant` 보조 프로세스로 권한을 부여하려고 시도합니다(2026-12-28 로그에서는 아직 USB 연결 성공 미확인).
  DPF 값이 없을 때는 플로팅 창 대신 스팅어 아이콘을 띄우고, 값이 오면 기존 DPF 창으로 바뀝니다.
  연결 화면은 신호 확인 → 연결 → OBD 어댑터이며, 페어링된 기기와 주변 검색 기기를 이름·MAC으로 보여주고 고른 기기의 MAC을 저장합니다.
  OBD 요청표(서비스 01/22)와 값 환산, CAN/앱 계산 값 대체 처리, 예전 설정 이전(format 3), 주행 기록 CSV 열 41개 값(전체 49열),
  `BLUETOOTH`/`BLUETOOTH_ADMIN` 권한, versionCode 5(1.4) 변경이 들어 있습니다.
- 같은 버전에서 연결 페이지에 SD카드 복사 상태 표시(`SD 기록됨 HH:mm` / `새 기록 대기` / `복사 파일 없음`)를 추가했습니다. 이 화면은 SD카드를 읽기만 해서 판단합니다.
- 2026-12-28 v1.5 (versionCode 6): 실차 로그에서 나온 문제를 고쳤습니다. 배터리 `22ED27`의 0xFF 전압·전류·온도 숨김(전압은 `0142` 대체), TPMS 값이 아직 없을 때 `연결 중` 표시,
  DPF 잔량·DPF 온도 요청 30초, 연료 잔량 요청 60초와 주행 중 중앙값·변화 제한, DPF 차압 음수 0 보정, 재생 여부 깜빡임 제거,
  지원 PID 비트맵·명령별 첫 응답 원문(`obd rx …`)·USB 장치 목록 로그 추가, 블루투스 PIN 첫 시도 1234·시동 후 5초 대기, `UsbGrant`/`usb_grant_loop` 로그 추가.
  `stinger_log.sh`는 매 회차 `sig_*.csv`도 복사하고 첫 회차에 `usb_grant.log`를 복사합니다. `stinger_hook.sh`의 `usb_grant_loop`는 로그를 남기고 환경 변수를 명시합니다.
  자세한 내용은 [`../README.md`](../README.md) 0절에 적었습니다.
- 2026-12-28 v1.6 (versionCode 7): 2차 주행 로그에서 USB 권한 도우미가 `getDeviceList []`를 못 찾는 문제(`NoSuchMethodException`)를 확인해 LGE `getDeviceList(Bundle)`을 쓰도록 수정했습니다.
  EGR 항목(`egr/cmd/egerr`)·요청(`0169/012C/012D`)·화면 패널을 삭제했고(값 38개, CSV 46열), DPF 온도·차압(`22E0F1`)은 1초 우선 폴링(마지노선 2초)으로 바꿨습니다.
  `Poll` 순번·우선순위 스케줄러를 고쳐 부스트(010B) 순번 밀림과 느린 값 지연을 수정했고, 요청 사이 `sleep(150)`을 20ms로 줄였습니다.
  자세한 내용은 [`../README.md`](../README.md) 0b절에 적었습니다.
- 2026-12-28 v1.7 (versionCode 8): 부스트를 표준 `010B`(MAP) − `0133`(대기압)로 계산하도록 대기압 기본 출처를 `0133`으로 바꾸고(저장 형식 4), `0110` 공기량(MAF, g/s) 항목을 추가했습니다.
  OBDb/Kia-Stinger(CC BY-SA 4.0) 정의를 확인해 `22E003`(목표·실제 부스트 업스트림)과 `22E021`(ECU 터보 부스트·VGT/웨이스트게이트 듀티)은 연결 때 원문만 `obd probe`로 기록하도록 넣었습니다. 자세한 내용은 [`../README.md`](../README.md) 0c절에 적었습니다.
- 2026-12-28 v1.8 (versionCode 9): MAF(`0110`)와 DPF 온도·차압(`22E0F1`)을 빠른 요청 순환으로 옮겼습니다(둘 다 약 1.1초 갱신). DPF 온도와 차압은 같은 응답이라 차압만 빠르게 하고 온도를 늦출 수 없어 함께 빠르게 갱신합니다.
  요청 사이 쉬는 시간을 10ms로 줄이고, 빠른 요청에서 오는 느린 항목은 60초까지 유지하도록 했습니다. 자세한 타임테이블은 [`../README.md`](../README.md) 0d절에 있습니다.
- 2026-12-28 v1.9~v2.0 (versionCode 11): 미션(2201A0)을 느린 요청 3초로 옮기고, DPF 잔량 60초·재생 후 주행 2분·대기압 60초·냉각수 10초·TPMS 30초로 늦췄습니다.
  빠른 순환은 RPM·MAP·MAF·연료소모율·DPF 차압/온도(22E0F1) 5개로 약 0.7~0.9초 갱신입니다. 자세한 내용은 [`../README.md`](../README.md) 0e절에 있습니다.
- 2026-12-28 v2.1 (versionCode 12): USB/CAN ERROR 재연결 백오프와 로그 억제, 2018에서 거절되는 확장 DID probe(`22ECD0/22E003/22E021`) 제거,
  연료 잔량 필터 강화(정차 중에도 중앙값·표본당 0.5L 제한, 5분 공백 후 기준 재설정), DTE 0 꼬리값 제거, 부스트 게이지 눈금 −0.8~+1.6 bar 조정.
  자세한 내용은 [`../README.md`](../README.md) 0f절에 있습니다.
- 2026-12-28 v2.2 (versionCode 13): 다른 OBD 진단기 응답이 섞이면 능동 요청을 멈추고 ELM327 ATMA로 엿들어(`ATCRA7EX` 필터) 같은 항목 값을 갱신,
  다른 OBD 통신이 10초 끊기면 능동 요청 1회 재시도(연속 충돌 시 20→40→60초). 응답 혼입 파서 보강·로그 재생 시험(`replay.ps1`) 추가.
  ATMA 동작은 실차 검증 전이며, 자세한 내용은 [`../docs/DOUBLE_OBD.md`](../docs/DOUBLE_OBD.md)와 [`../README.md`](../README.md) 0g절에 있습니다.
- 2026-12-28 v2.3 (versionCode 14): 설정(`신호 확인 → 연결`)에 `UI 강화` 켜기/끄기 추가(기본 꺼짐). 켜면 RPM 오름/내림·고회전, 부스트·DPF 잔량 바와 숫자가 수치에 따라 색·끝 띠·잔상으로 강조됩니다.
  자세한 내용은 [`../README.md`](../README.md) 0h절에 있습니다.
- 자세한 파일별 변경과 OBD 요청표는 [`../docs/CHANGELOG.md`](../docs/CHANGELOG.md)에 전부 적었습니다.
- `LOG_COPY`는 그대로입니다. `stinger_hook.sh`, `stinger_log.sh`는 v1.5에서 바뀌었습니다(최신 파일로 교체 필요).

