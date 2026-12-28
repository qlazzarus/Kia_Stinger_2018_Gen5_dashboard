# 다른 OBD 송수신기와 공존하기 (v2.2)

이 문서는 2018 Stinger 대시보드 앱 **v2.2 (versionCode 13)** 에 들어간 다른 OBD 진단기 공존 기능을 정리한 것이다.
v2.1 위에 만든 `double-obd` 브랜치에서 개발·PC 시험한 뒤 v2.2로 `main`에 합쳤다(앱 소스 versionName `2.2`, `build.ps1` versionCode 13).

## 배경 (실차 로그)

같은 OBD 버스에 다른 진단기(우리가 제어할 수 없는 외부 기기)가 있으면 우리 어댑터의 응답 문자열에 남의 응답이 섞여 들어온다.
v2.0 실차 로그 예:

- `obd rx 0105 OK ... 7E80341056A 7E8102562ED01...` — 우리 `0105` 응답 뒤에 남의 `22ED01` 멀티프레임 응답이 붙음
- `obd rx 0140 OK ... 7E8100F62ED29... 7E803410469` — 남의 `22ED29`와 `0104`가 섞임
- 남의 멀티프레임이 우리 버퍼를 덮거나 이어짐 번호가 겹치면 `2201A0 NONE`·`22ED03 NONE`·`22ED27 NONE`처럼 우리 응답이 잘림

## 1. 응답 파서 보강 (`Elm.parse`, `Poll`)

- 멀티프레임 첫 프레임의 첫 6바이트가 **이 요청의 응답 모양**인지 확인한다 (`Elm.headMatches`).
  - 양성 응답: 서비스 `01`이면 `41 <PID>`, 서비스 `22`이면 `62 <DID hi> <DID lo>`
  - 부정 응답: `7F <sid>`
- 모양이 다르면 그 응답의 첫 프레임·이어짐 프레임을 끝까지 무시한다(`foreignOpen`). 첫 프레임 없이 온 이어짐 프레임도 무시한다.
- 우리 응답을 찾은 **뒤에도 남은 줄을 계속 읽어** 남의 응답이 섞였으면 `Reply.foreign = true`로 알린다(엿듣기 전환 판단용).
  - 첫 프레임 없이 온 이어짐 프레임, 이어짐 번호가 틀린 경우도 충돌 흔적으로 본다.
  - `7F <sid> <code>`는 요청 번호가 없어 남의 거절과 구분할 수 없다. 그래서 `7F`는 우리 것으로 보고 `foreign`을 세우지 않는다.
    대신 `Poll`이 **2번 연속** 받아야 미지원(`never`)으로 확정하고, 첫 거절 뒤 2초 후 한 번 더 묻는다.
    `ObdLink.refused`(화면의 미지원 표시)도 `Poll.never(key)`가 참일 때만 넣는다.

## 2. 엿듣기 조각 (`Sniffer`, `SniffGate`)

### `Sniffer` — ATMA 프레임 → OBD 응답 재조립

- ATMA 한 줄(`7E8 10 25 62 ED 01 …` 또는 공백 없는 `7E8102562ED01FFFF7E`)을 헤더별 ISO-TP로 재조립한다.
- 응답 `41 <PID>` → `0x10000|PID`, `62 <DID>` → `0x220000|DID` 키로 `Model.frame`에 그대로 넣을 수 있는 데이터를 만든다.
- OBD 헤더(7E0~7EF, 7A0~7AF, 7C0~7CF, 7D0~7DF)가 아닌 차량 CAN(545 등)은 무시한다.
  3초 넘게 끊긴 조립 버퍼는 버리고, 이어짐 번호가 틀리면 그 버퍼를 버린다.
- `activity()`/`activityLine()`으로 그 줄이 OBD 요청·응답이었는지 알려 준다(조용함 판단용).
- 7E8(ECM)과 7E9(TCU)처럼 다른 헤더의 멀티프레임이 프레임 단위로 섞여도 헤더별로 따로 맞춘다.

### `SniffGate` — 능동 ↔ 엿듣기 전환과 10초 백오프

- 능동 응답에 남의 응답이 섞이면(`foreign`) 즉시 엿듣기로 들어간다.
- 엿듣는 동안 다른 OBD 통신(`Sniffer.activity()`)이 보이는 한 계속 엿듣기만 한다. OBD가 아닌 차량 CAN은 조용함 판정에 넣지 않는다.
- 마지막 다른 OBD 통신 뒤 **10초(QUIET_MS)** 조용하면 ATMA를 빠져나와 능동 요청을 한 번 보내 본다.
- 재개 직후(HOLD_MS 15초 안) 또 부딪히면 조용함 기준을 2배씩 늘린다: 10 → 20 → 40 → 60초(상한).
- 30초(RESET_MS) 부딪힘 없이 능동 폴링을 이어 가면 단계를 0으로 되돌린다.
- 엿듣기를 시작하지 못하거나 그만두면(`abort`) 능동으로 돌아가고 단계를 하나 올린다.

## 3. 실행부 연결 (`Elm` ATMA, `ObdLink`, `Core`)

### `Elm` — ATMA 읽기/멈추기

- `monitorStart()`: 입력 버퍼를 비우고 `ATCFC0`(흐름 제어 끄기, 방어용) → 수신 필터 설정 → `ATMA`를 보낸다.
  - ELM327 문서상 모니터 모드에서는 CAN ACK/흐름 제어를 보내지 않는다(무음). `ATCFC0`는 클론 대비 방어용이다.
  - **수신 필터는 `ATCRA7EX`** (7E0~7EF = ECM·TCU 요청/응답만). 블루투스 SPP 대역폭을 지키기 위해서다.
    `7EX` 와일드카드를 거절하면 `ATCRA7E8`(ECM 응답만), 그것도 안 되면 `ATCRA`(해제)/`ATAR`(전체) 순으로 물러난다.
    실제로 걸린 필터 문자열(`7EX`/`7E8`/`ALL`)을 돌려준다.
  - ELM327 문서상 `ATMA`는 이전에 설정한 CAN 필터(`CRA`/`CF`/`CM`)를 그대로 따르므로 필터를 명시적으로 바꾼다.
- `monitorLine(ms)`: '\r'까지 한 줄을 읽는다. Bluetooth 패킷처럼 조각나 들어와도 부분 줄을 `monBuf`에 남겨 다음 호출에 잇는다. `>`를 받으면 `monitoring()=false`.
- `monitorStop()`: `\r`를 보내 멈추고 `>` 프롬프트까지 읽는다. `monitorAbort()`는 `?` 거절처럼 ATMA가 시작되지 않았을 때 I/O 없이 상태만 되돌린다.
- 멈춘 뒤 첫 `ask()`의 `target()`이 `ATCFC1`·`ATSH`·`ATCRA<rx>`·`ATFCSH/FCSD/FCSM1`을 다시 세운다.

### `ObdLink` — 전환과 전달

- 능동 폴링 중 `Reply.foreign`이면: `poller.resetMiss()` → `gate.foreign(t)` → 로그 `obd ▲ 다른 OBD 응답 감지 → 엿듣기(ATMA)` → 능동 요청 중단.
- 다음 바퀴부터 `sniffOnce()`: `monitorStart()` → 상태 `연결됨 · 엿듣는 중(ATMA 7EX)` → 줄마다 `Sniffer.feed`/`gate.line` →
  완성된 응답은 `onSniff(key, d, t)`로 `Core`에 넘겨 `Model.frame(key, d, t)`로 넣는다.
  - 새 키가 처음 완성될 때만 로그 `obd sniff <명령> <바이트>B` (예: `obd sniff 010C 2B`, `obd sniff 22ED01 34B`).
  - 한 바퀴에 최대 100ms/400줄만 처리하고 `loop()`로 돌아가 USB 변화·시간 확인을 계속한다.
- 10초 이상 조용하면: `monitorStop()` → 로그 `obd 엿듣기 끝(N개 응답) → 능동 재시도` → 상태 원래 연결 문구로 복귀 → 다음 바퀴에 능동 요청 1회.
- `ATMA`가 `?`로 거절당하면 이 연결에서는 `sniffBroken=true`: 엿듣기를 끄고 능동 폴링 + `Elm.parse`의 남의 응답 무시만 계속한다(로그 `obd ▲ 이 어댑터는 ATMA 엿듣기를 지원하지 않음`). 재연결하면 다시 시도한다.
- 엿듣기 중 I/O 오류는 기존처럼 연결을 닫고 백오프(1→2→4→8→15초)로 재연결한다. 연결이 끊기거나 새로 맺어지면 `resetSniff()`로 전환 상태를 지운다.
- `Core.onSniff`: 받은 키를 그대로 `Model.frame`에 넣는다. 다른 진단기가 요청한 항목 중 우리 요청표와 같은 키(010C·010B·0110·0105·015E·0142·22E0F1·22ED01 등)는 화면·CSV가 자동으로 갱신되고, 모르는 키(0104·22ED05·22ED29 등)는 저장만 되고 표시에는 쓰이지 않는다.

## 시험 결과 (2026-12-28)

### `CoreTest` — 568 checks, 0 failed

- 1단계(458) + Sniffer 45 + SniffGate 32
- 이번에 추가(33): `Elm.parse` foreign 표시 17개, FakeElm을 쓴 ATMA 모니터 시험 14개, `Poll.never` 2개
  - 실제 로그 문자열(19:46:06 0105 + 22ED01, 21:07:35 0133 + 0104 + 22ED05)로 `foreign` 확인
  - 남의 첫 프레임이 먼저 와도 우리 값 OK + foreign, 이어짐 프레임만 남은 경우 NONE + foreign, 다른 서비스 7F는 foreign, 통신 오류는 foreign 아님
  - `FakeElm`: `ATCFC0` → `ATCRA7EX` → `ATMA` 순서, 줄 읽기, `\r` 멈춤, 다음 `ask()`에서 `ATCFC1`·`ATSH7E0` 복원과 정상 응답

### 로그 재생 (`app/replay.ps1`, `app/test/LogReplay.java`) — 103 checks, 0 failed

2026-12-28 로그 17개(`E:\StingerDash\log`):

- 줄 수: `obd rx` 284 + `obd probe` 262, BUS(`CAN ERROR`) 427줄 포함. 현재 요청표에 없는 옛 명령 118줄은 `Elm.parse` 재생에서 제외.
- `Elm.parse`: 로그 상태와 일치 428 / 불일치 0, 응답 바이트 94 / 94 일치, foreign 표시 15줄.
- `Model` 값 77 / 77 일치.
- `Sniffer`: 프레임 391 → 메시지 111, 그중 다른 진단기 9개: `22ED01`×4, `0104`×2, `22ED05`×2, `22ED29`×1.
  - 현재 화면 항목과 직접 겹치는 것은 `22ED01`(대기압 대체)뿐이다. `0104`는 표준 PID지만 앱 항목에 없다.
  - 로그가 명령별 첫 응답만 남기므로 다른 진단기의 전체 폴링 목록은 아니다.
- 로그 흔적만으로 계산한 전환:
  - `sig_20261228_194254.csv`: 남의 응답 238742~243374 ms → 238742 ms에 엿듣기 진입 시 253374 ms(+10초) 재시도
  - `sig_20261228_210731.csv`: 남의 응답 41854~47780 ms → 41854 ms에 엿듣기 진입 시 57780 ms(+10초) 재시도

## 이 시험이 못 하는 것 / 실차에서 확인할 것

- 로그에는 ATMA 출력 자체가 없다. 아래는 **Vgate iCar Pro 2S(블루투스 주력)** 와 OBDLink EX로 실차 확인이 필요하다.
  - `ATCRA7EX` 와일드카드 수용 여부(로그의 상태 문구 `연결됨 · 엿듣는 중(ATMA 7EX)`로 확인, 거절 시 `7E8`/`ALL`로 물러남)
  - ATMA 줄 형식이 `Sniffer`가 읽는 `7E8<PCI><데이터>`(ATH1·ATS0)와 같은지. `obd sniff …` 줄과 `signals`/drive CSV로 확인
  - ATMA를 멈춘 뒤 첫 요청(`SEARCHING...`·프로토콜 재초기화 포함)이 정상 응답하는지
  - Bluetooth SPP에서 7EX 필터로도 버퍼가 넘치지 않는지. 7EX는 TPMS(7A8)·연료(7CE) 응답을 거르므로 엿듣는 동안 그 값들은 오래되면 `—`가 된다(엿듣기 끝나면 복귀).
- 다른 진단기가 **같은 서비스·같은 PID/DID**를 동시에 물으면 첫 프레임 모양이 같아 `Elm.parse`가 구분할 수 없다(한계).
- 우리 요청이 TCU/TPMS/연료 제어기(ATCRA 7E9/7A8/7CE)로 가는 동안에는 ECM(7E8)의 남의 응답이 ELM 필터에 걸러져 보이지 않는다.
  빠른 순환 대부분이 ECM 요청이라 다음 ECM 요청에서 감지된다.

### 다음 주행 로그에서 볼 줄

- `obd ▲ 다른 OBD 응답 감지 → 엿듣기(ATMA)`
- `obd 연결됨 · 엿듣는 중(ATMA 7EX)` (필터가 7E8/ALL이면 그렇게 찍힘)
- `obd sniff 010C 2B`, `obd sniff 22ED01 34B` …
- `obd 엿듣기 끝(N개 응답) → 능동 재시도`
- `obd 연결됨 · Android-Vlink` (능동 복귀. USB면 `연결됨 · USB OBD (FTDI)`)
