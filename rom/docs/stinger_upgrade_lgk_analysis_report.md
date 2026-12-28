# 기아 스팅어(LGE/koecn, Android 4.2.2) `upgrade.lgk` 검증 파이프라인 및 ADB/CarPlay 병행 분석 보고서

- 작성일: 2026-12-27
- 대상 펌웨어: 기아 스팅어 표준형 5세대 `CK.KOR.SOP.061.250114.STD_M` (`C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\upgrade.lgk`)
- 방식: 정적 역공학(디스어셈블리, 문자열/xref, 복호화 평문/파티션 검증). **실기기 테스트는 미수행**.
- 원본 파일: `C:\Users\sunwoo\Downloads\NaU\Stinger_Navigation\upgrade.lgk` (1,206,704,697 B)
- 복호화 평문: `C:\Users\sunwoo\AppData\Local\Temp\opencode\stinger\lgk_out\upgrade.lgk.decrypted`
- 주요 도구/산출물: `lgk_unpacker.exe`, `updis2.py`, `recdis3.py`, `Fnv2.java`, `ter_fields.py`, `parse_records.py`, `rec_xrefs5.py` 등

---

## 0. 결론 요약

| 질문 | 결론 |
|---|---|
| 순정 `upgrade.lgk` 내부(부트/시스템 파티션)를 수정·재패키징한 뒤 **UI 업데이트(LGK 경로)**만으로 ADB를 켤 수 있는가? | **가능** (암호학적 서명 차단점 없음). 단 실기기 검증 미수행 |
| LGK 전체에 RSA/ECDSA 서명이 있는가? | **없음**. `lpr1_verify_rsachecksum`은 문자열만 존재(dead). `lpr1_verify_checksum`(SHA-256)은 `previous_go` 스플래시 복원 전용 |
| 전(全) 파일 무결성 검사 | 키 없는 **FNV-1a 32bit** (암호문 본문 `[0, size−0x804)` 기준). 저장 위치도 해시 대상에서 제외된 TER 헤더 안(`TER+0x7bd`) → 재계산 가능 |
| 파티션별 검사 | recovery에서 write 후 **이미지 자체의 끝 0x20 B SHA-256 trailer**와 비교. trailer도 이미지에 포함되어 재계산 가능. `partoffs==0x40000000`인 파티션만 검사(VTTS/MICO 제외) |
| 복호화 | AES-128-CTR. 키는 파일 끝 TER 헤더(+4, +0x204 seed) + 바이너리 내 고정 테이블에서 유도 → 외부 비밀키 없음, 재암호화 가능 |
| RSA가 실제로 쓰이는 곳 | recovery의 **OTA `update.zip` 설치 경로만** (`/res/keys`, mincrypt v2 RSA-2048, `otacerts.zip`의 releasekey와 동일 키). `upgrade.lgk` 경로와 무관 |
| CarPlay(유선) + ADB 둘 다 쓰기 | **가능**. USB는 CarPlay 모드(`iap2,ncm`/`usb_host`) 그대로 두고, PC를 USB host로 연결해 CarPlay 모드가 만드는 **USB NCM(`ncm0`) 링크 위 TCP ADB 5555**를 사용. Wi-Fi 모듈 불필요. 단 PC와 아이폰은 같은 USB 포트를 동시에 점유할 수 없음 |
| USB ADB(`mtp,adb`)와 CarPlay 동시 사용 | **불가**(같은 USB 포트의 역할이 상호배타적). 부팅 시 항상 `usb_device`로 고정하면 ADB는 되지만 CarPlay/AA/충전 불가 |

---

## 1. LGK 컨테이너 구조와 복호화

### 1.1 파일 구조
- `upgrade.lgk` = AES-128-CTR 암호문 본문(`filesize − 2052` B = 1,206,702,645 B) + 파일 끝 **2052(0x804) B `TERJ` 헤더**.
- TER 헤더 실측값 (`ter_fields.py`):

| TER 오프셋 | 값 | 의미 |
|---|---|---|
| 0x000 | `TERJ` (0x4a524554) | 매직 |
| 0x004 | 0x7ef738db (`%27 = 21`) | 키 파생 seed2 |
| 0x204 | 0x5ac0cb4a (`%27 = 16`) | 키 파생 seed1 |
| 0x404 | 0x7e955953 (`%1000 = 947`) | 해시 슬롯 인덱스 선택자 |
| 0x40a + 947 = **0x7bd** | **0x71782d7d** | FNV-1a 32bit 해시 저장 슬롯 |

### 1.2 파일 오픈/키 셋업
- `upgrade_parser` `0xa034` / recovery `0x66388`:
  - `fopen("rb")` → `fseek(SEEK_END, −0x804)` → `ftell`(전체 크기 저장, `0x1722c`) → 0x804 B를 `lgu_ctx`(`0x17244`)로 `fread`
  - 앞 3바이트 `'T','E','R'` 검사(실패 시 `fclose`, `−0x194`)
  - `0x9ee4`에서 TER seed 기반 키 파생 → `fseek(0)` 후 fd 반환.
- `posixfs_open`(`0x91f8`): `0xa034`를 먼저 호출하므로 `upgrade.lgk`도 TER 셋업 후 열림. 경로가 `.lgu`로 끝날 때만 별도 레거시 분기(`0x9220`)를 탐.
- `0x9ee4` → `0xa304` 내부에서 `0xb300/b2f0/b3e8/b358` 호출(AES 키 스케줄/CTR 준비).
- `lgk_unpacker.exe`가 도출한 키: key1 `48651a7d4c5a2034196f2310285e7d4f`, key2 `9a88669def8318d397a6acdc434abf01`, 세션키 `12596b205247371f072744367b1b361b`.
- 복호화된 평문에서 `UPGRADE` 헤더 및 파티션 SHA-256 trailer가 정상 일치함으로써 복호화 방식이 검증됨.

### 1.3 복호화 평문 구조
- offset 0: `"UPGRADE"` + offset 7: `"TEST"`(또는 `"MASS"`) + 지문/버전 문자열 포함 **0x191 B main header**
  - 헤더 내 이미지별 지문 슬롯: `lgu_ctx + idx*0x95 + 0x67` (예: `.20250114.1132` 형태의 16 B 날짜/시간 세그먼트)
- offset 0x191부터 **14 B 레코드 헤더 + body** 연속:
  - `tag(4) | imgid(u8) | flags(u8) | partoffs(u32 LE) | size(u32 LE)`

| tag | imgid | flags | partoffs | size | body offset |
|---|---|---|---|---|---|
| RECO | 0 | 0x06 | 0x40000000 | 0xbbf820 (12,318,752) | 0x19f |
| BOOT | 1 | 0x7b | 0x40000000 | 0x25e84 (155,268) | 0xbbf9cd |
| BIMG | 2 | 0x01 | 0x40000000 | 0xa8a820 (11,053,088) | 0xbe585f |
| SYST | 3 | 0x02 | 0x40000000 | 0x28500020 (676,331,552) | 0x167008d |
| SNAP | 4 | 0x0b | 0x40000000 | 0x705f020 (117,829,664) | 0x29b700bb |
| SSNP | 5 | 0x11 | 0x40000000 | 0x6efe020 (116,383,776) | 0x30bcf0e9 |
| VTTS | 6 | 0x74 | 0x1002c | 0xfa00000 (262,144,000) | 0x37acd117 |
| MICO | 7 | 0x7f | 0x00000000 | 0xa000f0 (10,486,000) | 0x474cd125 |

- body 시작 offset은 `이전 body + size + 14`와 정확히 일치.
- 참고: RECO body는 `ANDROID!` 부트 이미지(kernel+ramdisk, 12.3 MB), BOOT body는 zImage(ARM, 155,268 B)로 시작.

---

## 2. 업데이트 실행 파이프라인

### 2.1 normal boot `upgrade_parser`
- `init.koecn.rc` L351–386:
  ```
  service upgrade /system/bin/upgrade_parser
      disabled
      oneshot
  on property:sys.upgrade.state=check|copy|integrity|go|micom_emergency|gps_emergency|retry|previous_go|state_clear|version_check
      start upgrade
  ```
  - `corrupted/same/upgrade/backup/done/restore` → `confirm_upgrade`(셸 스크립트: `am broadcast -a com.lge.action.UPGRADE_STATE_CHANGED com.lge.upgrade`)
- `main_lpr1`(`0x8800`) 상태 분기:
  - `"check"`(0x882e): `NOINTEGRITY` 프로퍼티 확인.
    - `"YES"` → `"upgrade"` 문자열로 `0x62cc` 브로드캐스트
    - 아니면 `0x78c8`(버전/파일 체크) 결과를 `0x62cc`로 브로드캐스트
  - `"integrity"`(0x8882): `0x63ec`(`mainlpr1_check_upgrade_integrity`) 호출
  - `"go"`(0x8885): `0x673c` 호출 → misc 파티션 기록 + 상태 `"start"` (실제 파티션 write는 recovery에서)
  - `"previous_go"`(0x8c44): `0x8268` → 스플래시 복원(`0x81a8`) 및 SHA-256 검증(`0x38b8`)
  - `"state_clear"`(0x8956): `0x83c4`/`0x84e8`
  - `"retry"`(0x89c2): `/ivibackup/modem` 삭제 등
  - `"none"`(0x8c64): `miscpartition_disable`(`0x1c28`)

### 2.2 UI 상태 머신
- `UpgradeStateService.smali` `requestUpgradeIntegrity()` (L14594–14603): `sys.upgrade.state = "integrity"` setProp 후 `cP()/ch()/cj()`.
  - 호출 경로: `cU()`(경로가 none 아님), `ci.onFinish()`(CountDownTimer 10초), `UpgradeChecker`의 `h.run()` → `UpgradeStateManager.requestUpgradeIntegrity()`.
- `UpgradeStateService` L14587 부근: `"version_check"` 설정.
- `UpgradeStateService.x(String)`/`y(String)` (L11668–11725):
  - `state=="go"` 수신 시 `y("recovery")` → `PowerManager.reboot("recovery")`.
- `UpgradeCheckBox_smali`의 `UpgradeChecker`/`UpgradeWindow`/`g.smali`/`k.smali` 등이 `sys.upgrade.state`/`misc.upgrade.*` 세팅·감시, `"SET_UPGRADE_STATE"` 브로드캐스트.
- `UpgradeChecker` L7058 부근: `misc.upgrade.down="disable"`, `misc.upgrade.cartype.check="YES"`, `misc.upgrade.engmode="DDE"` 등 초기화.
- `UpgradeChecker` L2217 부근: `state=="go"`일 때 스토리지 상태 변경 무시.
- `UpgradeChecker.getChnUSBUpgrade()`/`enableChnUSBUpgrade(Z)`:
  - `misc.upgrade.engmode`(기본 `"DDE"`)의 3번째 문자를 `E`/`D`로 토글 → **ChnUSBUpgrade 플래그**(서명 우회 아님).
- `UpgradeUtil.isUpgradeIntegrityStarted()`/`isUpgradeStateIntergtiry()`: `sys.upgrade.state=="integrity"` 확인.

### 2.3 recovery 설치 경로
- recovery `main`(`0x9d8c`)이 시작 직후 `0xa5e4`에서 `main_update`(`0x1c610`) 호출.
- `main_update`(`0x1c610`):
  - `misc.upgrade.time/times/errortype/result`, `misc.upgrade.startid`, `sys.upgrade.blk` 등 읽음
  - 이미지 인덱스 조회(`0x179fc`/`0x14624`) 후 `upgradeimage`(`0x2b008`) 호출(`0x1d43e`)
  - `0x2b008` 내부에서 `0x2bc04`(대용량 MULTIFILE 이미지 처리, 일반 이미지는 <0 반환 후 일반 경로) 호출 후 `LGUInitDecrypt`(`0x29c8c`), `LGUFileSeek`(`0x29f60`), `LGUDecryptData`(`0x29ee8`)로 복호화하며 `/dev/block/mmcblk0p<N>`에 write
  - write 후 `0x2bb3e`에서 `verify_upgradeimage`(`0x2aca4`) 호출
  - write 전/후 `0x2a5e4`, `0x2bc04`, `0x2afb4` 등 보조 함수 호출
- `recovery` main의 OTA `update.zip` 설치 분기(함수 `0xba9c`)에서만 `/res/keys` RSA 검증 수행.

---

## 3. 검증 단계별 표

| # | 단계 / 주체 | 검사 대상 | 방식 (분류) | 키/비밀 | 통과 조건 | 근거 (파일·함수·문자열) | 수정 파일로 우회 |
|---|---|---|---|---|---|---|---|
| 1 | 파일 오픈 (`upgrade_parser` `0xa034`, recovery `0x66388`) | 파일 끝 2052 B | 구조 검사 (TER 매직) | 없음 | `'T','E','R'` | `fseek(−0x804)`, `fread(0x804)`, `cmp 0x54/0x45/0x52`, 불일치 −0x194 | 그대로 유지 |
| 2 | 본문 복호화 (`0x9ee4`→`0xa304`; recovery `LGUInitDecrypt` `0x29c8c`, `LGUDecryptData` `0x29ee8`) | 암호문 본문 | **대칭키 암호화 AES-128-CTR**, MAC 없음 | TER seed + 고정 테이블 | 복호화 성공 | `lgk_unpacker` 동일 키 도출, 복호화문 `UPGRADE`·SHA-256 trailer 일치 | 재암호화 가능 |
| 3 | main header 검사 (`0x3398`, `0x3306`; recovery `0x160??`) | 평문 헤더 | 문자열 매직 | 없음 | `"UPGRADE"` + `"+7: MASS/TEST"` | `lpr1_openupgradefile`; `0x3306` strncmp; "main header is already read." | 평문에서 그대로/수정 가능 |
| 4 | 버전 체크 (`0x78c8` → `lpr1_matchfingerprint` `0x2608`) | fingerprint 16 B | 문자열 비교 (`.20` 뒤 16 B) | 없음 | header > device = New | `0x2664` dev/headfingerprint 로그, `0x26d2/0x26e4/0x26f4` New/Same/Old; `0x5c68` → `ro.build.fingerprint` | 헤더 지문 날짜 상향 가능 |
| 4-1 | 동일/구버전 허용 (`0x31e4`→`0x3260`, `0x3274`; recovery `0x15fc4`, `0x16078`) | 프로퍼티 | 문자열 비교 | 없음 | `misc.upgrade.force=="1"` 또는 `misc.upgrade.down=="enable"` | "force upgrade is allowed!"(0x322a), "upgrade down is allowed!"(0x32c0) | UI 플로우/프로퍼티에 의존 |
| 5 | **전체 파일 무결성** `lpr1_check_teruten_integrity` (`0x3aec`) | **암호문 본문** `[0, size−0x804)` | **FNV-1a 32bit (비키드 체크섬)** | 없음 | FNV == `*(u32*)(TER+0x40a+(TER[0x404]%1000))` = `TER+0x7bd` | `0x9d80`(0x2000 청크 fread + `0xa350`), `0x9e84` 비교, 실패 −403("LGUCheckHash() [-403]") | **재계산 후 `TER+0x7bd` 4 B 패치** |
| 5-1 | NOINTEGRITY 백도어 (`0x63ec`, `0x883c`) | 프로퍼티 | 문자열 비교 | 없음 | `NOINTEGRITY=="YES"`면 즉시 `"backup"`(검사 생략) | `0x650a` "NOINTEGRITY", `0x6666/0x6672` "backup"; `0x883c–0x8876` | (프로퍼티 설정 가능 시 우회) |
| 6 | `mainlpr1_check_upgrade_integrity` (`0x63ec`) | 위 결과 래핑 | 상태 전이 | 없음 | 성공 시 `"backup"`, 실패 시 `"corrupted"/"fileopen_fail"/"fail"/"none"` | `0x3aec` 호출 `0x659c`, `0x528c` 호출 `0x665e`; 호출자 `0x8896`(integrity), `0x8fe0`(auto) | 5번 통과 시 통과 |
| 7 | `lpr1_verify_checksum` (`0x38b8`) | 스플래시 백업 이미지 | **SHA-256** (비키드, 파일 끝 0x20 B 비교) | 없음 | size−0x20 SHA-256 == 끝 0x20 B | 호출자 `0x8244`(`0x81a8` 내부) ← `0x831e`(`previous_go` `0x8268`), "restore splash src/dst", mmcblk0p12→p8 | **LGK 경로와 무관** |
| 8 | `lpr1_verify_rsachecksum` (문자열만 존재) | — | **없음(dead)** | — | — | `upgrade_parser`/`recovery` 모두 코드 xref 0건 (recovery 문자열 `0x9196f…` NO-REF) | 해당 없음 |
| 9 | misc 기록/재부팅 (`0x673c` → `0x1afc`, `0x1c5c`; UI `x("go")`) | misc 파티션 | 없음 | 없음 | 상태 `"start"` 기록, UI가 `reboot("recovery")` | `miscpartition_enable`, `misc.upgrade.result`, `UpgradeStateService.x/y` | UI 정상 플로우 |
| 10 | recovery 파티션 write (`0x1c610` → `0x2b008`) | 각 파티션 | **대칭키 복호화(AES-CTR)** 후 write | TER seed | write 성공 | `upgradeimage`, `LGUInitDecrypt`, `LGUDecryptData` | 재암호화 |
| 11 | recovery `verify_upgradeimage` (`0x2aca4`) | write된 파티션 | **SHA-256 (비키드, 이미지 내장 trailer)** | 없음 | `partoffs==0x40000000`일 때 size−0x20 SHA-256 == 마지막 0x20 B | `0x2ad16` 로그, `0x2aeba` "finalized SHA256", `0x2af0a` 비교 루프, 실패 시 `0x2a5e4(part,0)` + "md5 verification error."; `partoffs≠0x40000000`(VTTS/MICO)면 "image is not md5 image"로 skip | **trailer 재계산·삽입** |
| 12 | OTA `update.zip` 검증 (recovery `0xba9c` → `verify_file` `0xe698`) | update.zip | **RSA-2048 (mincrypt v2) + whole-file 서명** | `/res/keys`(공개키), `otacerts.zip` releasekey | 서명 검증 성공 | `/res/keys`(`0xbb40`, `0xbd00`), "Verifying update package..."(`0xbd0e`), "verify_file returned %d"(`0xbd48`), "signature verification failed"(`0xbd54`), "whole-file signature verified against key %d"(`0xe97c`) | **LGK 경로에서 호출 안 됨** (`0xba9c` 호출자 `0x8a24`, `0xa6b6`, `0xebe8`뿐) |
| 13 | `Stinger_Navigation.ver` | 파일 목록 | CRC32(4번째 필드) | 없음 | crc32(upgrade.lgk)=1331723460 | `ver_check2.py`: `zlib.crc32(upgrade.lgk)==1331723460`; `upgrade_parser`/`recovery`에 "Stinger"/"Navigation.ver" 없음 | LGK 검증과 무관 |
| 14 | `misc.upgrade.engmode` | 프로퍼티 | UI 모드 토글 | 없음 | 3번째 문자 'E'=ChnUSBUpgrade | `UpgradeChecker.getChnUSBUpgrade/enableChnUSBUpgrade`; recovery `0xdd48`는 첫 글자 'E'면 UI 플래그만 set (기본 `"DDE"`) | 서명 우회 아님 |

---

## 4. 핵심 포인트 상세 근거

### 4.1 전(全) 파일 무결성 — FNV-1a 32bit (키 없음)
- `lpr1_check_teruten_integrity`(`0x3aec`):
  - `0x3358`로 open된 fd/FILE(전역 `0x15000`)를 `0x9d80(FILE*)`가 raw 파일 offset 0부터 `size−0x804`까지 0x2000 B씩 `fread`하며 `0xa350`(FNV-1a: offset basis `0x811c9dc5`, prime `0x01000193`) 누적.
  - `0x9e84`: `idx = *(u32*)(lgu_ctx+0x404) % 1000`(magic `0x10624dd3` 사용) → `lgu_ctx+0x40a+idx` 4 B를 running hash(`*0x18818`)와 비교. 동일 → 0, 불일치 → `−403`.
  - 실측(`Fnv2.java`): `FNV1a(off=0, len=1206702645, init=0x811c9dc5) = 0x71782d7d` = `TER+0x7bd`(`0x40a+947`)의 값. (파일 offset = `filesize−19`.)
  - **암호문을 해싱**하며 해시 저장 위치는 해시 대상에서 제외된 TER 헤더 안 → 재암호화 후 FNV 재계산하고 `TER+0x7bd` 4 B만 교체하면 통과.
  - `sys.kill.lpr1=="KILL"`이면 중단.
- `NOINTEGRITY` 프로퍼티가 `"YES"`이면 `0x63ec`가 즉시 `"backup"` 반환, `main_lpr1` `"check"` 상태에서도 `"upgrade"`로 간주. 기본값 `"NO"`.

### 4.2 recovery의 파티션별 검증 — SHA-256 trailer
- `upgradeimage`(`0x2b008`) write 후 `0x2bb3e`에서 `verify_upgradeimage`(`0x2aca4`) 호출.
- `0x2aca4`: `r3`(=레코드 `partoffs`)가 `0x40000000`이 아니면 `"image is not md5 image\n"` 로그 후 0 반환(검사 skip). `0x40000000`이면 write된 디바이스를 열어 `size−0x20` B SHA-256 → 마지막 0x20 B와 비교, 불일치 시 `0x2a5e4(part_id, 0)` + `"md5 verification error."`.
- 실측: SYST body(`0x167008d`, size `0x28500020`)에서 `size−0x20` B SHA-256 = `6b3b6cd80e9d359b201b743a6d5673ff5b130cdebf4e38ace53a22e6023f4871` = body 마지막 0x20 B (`parse_records.py` 검증).
- trailer는 이미지 데이터의 일부로 함께 write되므로 **수정 이미지의 SHA-256을 재계산해 끝에 붙이면 통과**. VTTS/MICO는 `partoffs≠0x40000000`이라 검사하지 않음.

### 4.3 RSA/서명이 적용되는 유일한 구간 (LGK 아님)
- recovery `0xba9c` 함수: `/res/keys` 로드(`0xbb40`, `0xbd00`) → `"Verifying update package..."`(`0xbd0e`) → `verify_file`(`0xe698`) → 성공/실패 문자열(`0xe97c`, `0xe9a0`, `0xbd54`).
- `/res/keys`: `v2 {64, 0xcba24e6d, {64 words modulus}, {64 words rr}}`; `otacerts.zip`의 `releasekey.x509.pem`(subject `OU=HEIVI,O=LGE`, 2015-03-26~2042-08-11, sha1WithRSAEncryption, 2048-bit)의 공개키 modulus와 **일치**, `n0inv`도 일치.
- 그러나 `0xba9c`는 recovery main의 OTA 설치 분기에서만 호출(`callers: 0x8a24, 0xa6b6, 0xebe8`). LGK를 처리하는 `main_update`(`0x1c610`) → `upgradeimage`(`0x2b008`) 경로에는 호출되지 않음.
- recovery 바이너리 내 `lpr1_verify_checksum`/`lpr1_verify_rsachecksum`/`lpr1_check_teruten_integrity`/`lpr1_check_upgrade_integrity`/`sys.upgrade.integrity`/`LGUCheckHash` 등 문자열은 전부 **참조 없음(NO-REF)**.
- `upgrade_parser`의 SHA-256(`0x38b8`)은 `previous_go`의 스플래시 복원(`0x8268→0x831e→0x81a8→0x8244→0x38b8`)에만 사용. `lpr1_verify_rsachecksum`은 dead string.

### 4.4 버전 체크와 force/down
- `lpr1_matchfingerprint`(`0x2608`): `ro.build.fingerprint`(`0x5c68`)와 헤더 지문(`lgu_ctx+idx*0x95+0x67`)에서 `".20"`을 `strstr`한 위치부터 16 B를 비교 → 헤더가 크면 `"New Version"`, 같으면 `"Same Version"`, 작으면 `"Old Version"`.
- 헤더 지문 날짜만 상향하면 New Version으로 통과(평문이므로 재암호화 시 수정 가능).
- 동일/구버전은 `misc.upgrade.force=="1"`(`0x3260`, recovery `0x15fc4`) 또는 `misc.upgrade.down=="enable"`(`0x3274`, recovery `0x16078`)일 때 허용 분기 존재.
- 원본의 하드웨어/카타입/스냅샷 체크(`hw_mismatch`, `cartype_mismatch`, `snapshotfileerror`)는 원본 헤더 필드 유지 시 통과.

### 4.5 `Stinger_Navigation.ver`
- 2행: `Stinger_Navigation|upgrade.lgk|345947|1331723460|1206704697|1` — 4번째 필드가 `crc32(upgrade.lgk)=1331723460`, 5번째가 파일 크기와 일치.
- `upgrade_parser`/`recovery`에는 `Stinger_Navigation`/`Navigation.ver` 참조 없음 → LGK 검증 장벽 아님(별도 navi 도구가 본다 해도 CRC32는 재계산 가능).

---

## 5. 수정·재패키징 절차 (LGK 경로)

1. 원본 `upgrade.lgk` 복호화(평문 추출).
2. 원하는 파티션 수정(예: boot.img ramdisk/init.koecn.rc, system 파티션 파일).
   - 가능하면 파티션 크기/오프셋 유지가 안전(크기 변경 시 레코드 size와 후속 body offset 재계산 필요).
3. 수정 파티션(`partoffs==0x40000000`: RECO/BOOT/BIMG/SYST/SNAP/SSNP)의 본문 마지막 0x20 B를 `SHA-256(body[0:size-0x20])`로 교체.
4. main header의 지문(`.YYYYMMDD.HHMM`)을 현재 기기보다 새 버전으로 상향(또는 same/down 허용 플로우 사용). `UPGRADE`/`TEST` 매직 유지.
5. TER 헤더(+0x000~0x803의 seed/선택자) 유지, 파생 키로 본문 AES-128-CTR 재암호화.
6. `TER+0x7bd`(=`0x40a + (TER[0x404]%1000)`) 4 B를 새 암호문 본문의 FNV-1a 32bit 값으로 패치.
7. 파일명 `upgrade.lgk`로 SD/USB에 두고 UI LGK 업데이트 진행 → `upgrade_parser` integrity(FNV) → `"backup"` → `"go"` → `reboot("recovery")` → recovery `main_update`가 복호화·write + SHA-256 trailer 확인 후 완료.

### PC 재패키징 검증 체크리스트
- 복호화 평문에서 8개 파티션 레코드(RECO/BOOT/BIMG/SYST/SNAP/SSNP/VTTS/MICO) 구조·크기 유지 확인
- 수정 파티션의 마지막 0x20 B가 해당 본문 `size−0x20`의 SHA-256과 일치하는지
- 재암호화 후 `TER+0x7bd`의 FNV-1a 값이 새 암호문 본문 `[0, size−0x804)`과 일치하는지
- 재언팩/복호화가 오류 없이 원본과 동일한 구조로 풀리는지

### 주의/리스크
- RSA 검증은 `update.zip` OTA 채널(`TelechipsSystemUpdater` → recovery `0xba9c`)에만 존재. LGK 경로를 타야 함.
- 실기기에서 재암호화 포맷/키 파생 구현이 정확해야 하며 오류 시 부팅 불가(브릭) 위험.
- 실기기 검증 미수행.

---

## 6. ADB 활성화 + CarPlay 병행 방안

### 6.1 인용된 “부팅 시 USB device 자동 전환” 계획 검토
- `init.koecn.rc` L34, L54: `setprop persist.sys.usb.config iap2,ncm`; L55–56: `sys.usb.mode/curmode=usb_host`; L57: `ifup ncm0`. (`default.prop`의 `persist.sys.usb.config=mtp,adb`는 부팅 시 덮어써짐.)
- `network-adb.sh`:
  - `usb_mode.dat == usb_device`: `setprop persist.sys.usb.config mtp,adb; sleep 2; setusbmode device`
  - `usb_mode.dat == usb_host`: `iap2,ncm; setusbmode host` 후 `start_networkadb()`: `eth0` `192.168.0.2/24`, GW `192.168.0.1`, `service.adb.tcp.port 5555`, `stop adbd; start adbd`
- `H.smali` `aO()`(L3110~): `/data/ATSON` 없으면 `setADBConnectType(null)` → `default-adb` 서비스: adbd stop, `iap2,ncm`, `setusbmode host`, **`usb_mode.dat` 삭제**.
- `setADBConnectType(String)`(L6739~): `usb_mode.dat`에 문자열 쓰고 `network-adb` 서비스 시작. `"usb_host"`/`"usb_device"`만 허용.
- `setusbmode` 바이너리 문자열: `change to device mode`, `USB host has switched to device`, `USB device has switched to host`, `[CARPLAY_CONNECT] ROLE SWITCH`, `ncm0` IPv6 설정 등. `init.tcc893x.usb.rc`: `sys.usb.config=iap2,ncm` → idVendor `18d1`, idProduct `4e45`, functions `iap2,ncm`, enable 1, **stop adbd**.
- `setprop sys.usb.config adb`만으로는 부족하고 `setusbmode device`가 필요. 공장 검증 순서는 `network-adb.sh`의 `setprop persist.sys.usb.config mtp,adb; sleep 2; setusbmode device`.
- 결론: 부팅 시 항상 `usb_device`로 고정하면 ADB는 되지만 **유선 CarPlay/AA/휴대폰 충전 불가**(같은 USB 포트의 host/device 역할 상호배타). 원복은 `default-adb.sh`(adbd stop 포함) 또는 `echo usb_host > /data/system/usb_mode.dat; network-adb.sh`.

### 6.2 Wi-Fi 없는 기기에서 CarPlay + ADB 병행 (권장: USB NCM 위 TCP ADB)
- Wi-Fi 모듈이 없어도 TCP ADB는 **IP 네트워크 인터페이스만 있으면** 됩니다.
- CarPlay 모드(`sys.usb.config=iap2,ncm`) 자체가 유닛 내부에 **`ncm0`**(CDC-NCM USB 이더넷) 인터페이스를 만듭니다(`init.koecn.rc` `ifup ncm0`, `setusbmode`의 `ncm0` 참조, gadget functions `iap2,ncm`, idVendor `18d1`/idProduct `4e45`). 커널에 `cdc_ncm`/`usbnet` 내장.
- 같은 USB 포트에 **아이폰 대신 PC를 USB host로 연결**하면 PC에 CDC-NCM NIC가 생성됩니다. 유닛은 USB 모드를 바꾸지 않고(`iap2,ncm`/`usb_host` 유지) `ncm0`에 IP만 부여 + adbd TCP 5555 기동하면 됩니다.
- **제안 부팅 스크립트(설계안, 실기기 미검증)** — `/system/bin/carplay-adb.sh`:
  ```sh
  #!/system/bin/sh
  [ -f /data/ATSON ] || touch /data/ATSON   # H.aO()->default-adb의 adbd stop 방지 (가능하면 post-fs-data 시점에 생성)
  sleep 5
  ifconfig ncm0 192.168.0.2 netmask 255.255.255.0 up
  setprop service.adb.tcp.port 5555
  stop adbd
  start adbd
  ```
  `init.koecn.rc`:
  ```
  service carplay_adb /system/bin/carplay-adb.sh
      class main
      user root
      group root
      oneshot
      disabled
  on property:sys.boot_completed=1
      start carplay_adb
  ```
- **PC(Linux 권장)**:
  ```bash
  lsusb                     # 18d1:4e45 확인
  ip link                   # cdc_ncm으로 생성된 NIC(usb0/enx…)
  sudo ip link set <iface> up
  sudo ip addr add 192.168.0.1/24 dev <iface>
  adb connect 192.168.0.2:5555
  adb devices -l
  adb root
  adb shell id              # uid=0(root)
  ```
  Windows는 CDC-NCM INF가 필요할 수 있으므로 Linux 노트북이 확실.
- **CarPlay**: USB에 아이폰을 꽂으면 동일 `iap2,ncm` 모드이므로 CarPlay 정상 동작. PC와 아이폰은 같은 포트를 동시에 쓸 수 없으므로 “평소 CarPlay, 작업 시 PC 연결” 방식.
- **확인 필요 사항**:
  1. PC(USB host)가 유닛 `iap2,ncm` composite gadget의 CDC-NCM 기능을 정상 바인딩하는지.
  2. `ncm0`에 `192.168.0.2` 고정 IP를 상시 부여할 때 아이폰 연결 시 CarPlay NCM 통신과 충돌/간섭이 없는지(문제 시 PC 연결 시에만 설정하도록 조건부 스크립트로 변경).
  3. `service.adb.tcp.port 5555; stop adbd; start adbd`가 `iap2,ncm` 상태에서 adbd TCP 리스너를 유지하는지(공장 `network-adb.sh`도 같은 방식이므로 가능성 높음).
- NCM은 PC-유닛 점대점 USB 링크이므로 Wi-Fi TCP처럼 주변에 노출되지 않음(단 `ro.adb.secure` 미설정/`ro.debuggable=1`이므로 링크된 PC는 인증 없이 root 접근 가능).

### 6.3 대안/백업
- **eth0 경로**: 공장 `network-adb.sh`는 host 모드에서 `eth0`에 `192.168.0.2/24`를 넣고 TCP ADB를 띄움(`ethernet_set.sh`에도 `eth0` 사용). 이 기기의 `eth0` 물리 연결처는 미확인. 접근 가능하면 `adb connect 192.168.0.2:5555`.
- **USB 모드 토글(B안)**: 기본 부팅은 CarPlay(host), ADB 필요 시에만:
  ```sh
  echo usb_device > /data/system/usb_mode.dat
  /system/bin/network-adb.sh
  ```
  → USB-A–A(또는 A–C+젠더)로 PC 연결 → `adb devices -l`. 복귀는 `default-adb.sh`(또는 `echo usb_host > /data/system/usb_mode.dat; network-adb.sh`). USB ADB 사용 중엔 CarPlay 불가.
  - 트리거: TCP ADB(A안)가 열려 있으면 `adb shell`에서 전환, 또는 `/system`에 루트 스크립트/앱/부팅 타이밍 트리거 추가. `/data/ATSON` 미존재 시 `H.aO()`가 `default-adb`로 되돌리는 것 주의.
- **Wi-Fi 가능성**: 커널(`RECO` boot image의 kernel)에 `bcmdhd`, `wlan%d`, `wifi_pwr` 드라이버 문자열이 있고 `init.tcc893x.rc`가 `init.tcc893x.wifi.broadcom.rc` import, `WifiManager` 사용 흔적(`MyMenu.odex`, `IviServer.odex`) 존재. 다만 실제 Wi-Fi 모듈 실장/안테나/동작 여부는 단정 불가하며 이 방안에는 불필요.
- **CarPlay와 USB ADB의 동시 사용은 불가**(포트 하나가 host↔device 상호배타). PC/아이폰을 동시에 꽂을 수 없다는 물리적 제약도 동일.

### 6.4 실차 검증 체크리스트
- (NCM/TCP A안) 부팅 후 CarPlay 정상 동작 + PC 연결 시 `18d1:4e45` 인식, PC NIC `192.168.0.1/24`, `adb connect 192.168.0.2:5555`, `adb devices -l`에 `device`, `adb root` → `id`가 `uid=0(root)`.
- (USB B안) `getprop sys.usb.mode` = `usb_device`, `getprop persist.sys.usb.config` = `mtp,adb`, `adb devices -l`에 `device`, `adb root` → `id` = `uid=0(root)`; 복귀 후 CarPlay 정상.
- 공통: `ro.adb.secure` 미설정(기본 0), `ro.debuggable=1` → 인증 팝업 없음.

---

## 7. 주요 주소/문자열/도구 인덱스

### 7.1 `upgrade_parser` (SYST `\bin\upgrade_parser`, ET_DYN, Thumb-2, 파일 offset=vaddr)
- `0xa034` TER 헤더 로드/FNV/키 셋업, `0x9ee4` 키 파생, `0xa304` AES 키 스케줄, `0x9d80` FNV-1a 파일 해시, `0xa350` FNV-1a, `0x9e84` `LGUCheckHash` 비교(−403)
- `0x91f8` `posixfs_open`, `0x9220` `.lgu` 분기
- `0x3398` `lpr1_openupgradefile`, `0x32f0`/`0x3306` "UPGRADE"/"MASS"/"TEST" 검사
- `0x3aec` `lpr1_check_teruten_integrity`, `0x38b8` `lpr1_verify_checksum`(SHA-256), `0x63ec` `mainlpr1_check_upgrade_integrity`, `0x528c` backup/prep, `0x8800` `main_lpr1`, `0x8d94` wrapper/entry
- `0x2608` `lpr1_matchfingerprint`, `0x78c8` version check, `0x31e4`/`0x3260` force, `0x3274` down, `0x673c` go handler, `0x8268` previous_go, `0x81a8` restore splash, `0x5f0c` copy(스플래시), `0x62cc` broadcast
- 전역: `0x14ee4` stack guard, `0x14eec`→`0x18818` FNV running, `0x14ef0`→`0x17244` lgu_ctx, `0x14ef4`→`0x17a48`, `0x15000` open FILE*, `0x1722c` 파일 크기, `0x151d4` main header buffer
- 주요 문자열: "LGUCheckHash() [-403]", "force upgrade is allowed!", "upgrade down is allowed!", "NOINTEGRITY", "lpr1_verify_rsachecksum : offset = %d, ..."

### 7.2 `recovery` (`recovery_ramdisk\sbin\recovery`, ET_EXEC, vaddr=file offset+0x8000)
- `0x9d8c` main(recovery), `0xa5e4` → `main_update` 호출, `0x1c610` `main_update`, `0x1d43e` → `upgradeimage` 호출
- `0x2b008` `upgradeimage`, `0x2bc04` `upgradelargeimage`(MULTIFILE), `0x2aca4` `verify_upgradeimage`, `0x2a5e4` 실패 처리
- `0x29c8c` `LGUInitDecrypt`, `0x29ee8` `LGUDecryptData`, `0x29f60` `LGUFileSeek`, `0x29fc0` `LGUReleaseDecrypt`, `0x66388` TER 헤더 셋업
- `0x147d8` `lpr1_getblkfilename`, `0x159cc` 경로 후보, `0x15fc4` `lpr1_get_upgrade_force`(misc.upgrade.force=="1"), `0x16078` `lpr1_check_force_downgrade`(misc.upgrade.down=="enable")
- `0xba9c` OTA update package verify(/res/keys, verify_file `0xe698`)
- `0xdd48` recovery UI 로케일/engmode 처리(misc.upgrade.engmode 첫 글자 'E' → UI 플래그)
- `0x2aca4` 내: `0x2ad16` "partition verifying start...", `0x2aeba` "finalized SHA256", `0x2aed4` "read sha2 checksum error", `0x2af0a` 비교
- `0x2b008` 내: "image is not md5 image", "md5 verification error.", "partition upgrade complete"
- `init.koecn.rc` L127/134/141: `usbmode_device`(`setusbmode device`), `usbmode_host`(`setusbmode host`), `usbmode_reset`; L394/400: `network-adb`/`default-adb` 서비스; `init.tcc893x.usb.rc`: `sys.usb.config=adb|iap2,ncm|mtp,adb` 등 처리; `init.tcc893x.wifi.broadcom.rc` 존재.
- `res\keys`: mincrypt v2 RSA-2048 공개키, `etc\security\otacerts.zip`의 releasekey.x509.pem과 modulus/n0inv 일치.

### 7.3 UI/프레임워크
- `iviserver_smali\com\lge\ivi\server\UpgradeStateService.smali`: `requestUpgradeIntegrity` L14594–14603; `x(String)`/`y(String)` L11668–11725; `cU()` L7760 부근; `requestUpgradeStart` 등
- `iviserver_smali\com\lge\ivi\server\H.smali`: `aO()` L3110~, `setADBConnectType` L6739~
- `iviserver_smali\com\lge\ivi\server\cm.smali`: `SET_UPGRADE_STATE` 브로드캐스트 수신 → `sys.upgrade.state` 설정
- `iviserver_smali\com\lge\ivi\server\UpgradeUtil.smali`: `isUpgradeIntegrityStarted`/`isUpgradeStateIntergtiry`(state=="integrity")
- `UpgradeCheckBox_smali\com\lge\upgrade\UpgradeChecker.smali`: L7058 부근 초기화, L2217 부근 go 처리, `getChnUSBUpgrade/enableChnUSBUpgrade`
- `ivi_smali\com\lge\ivi\upgrade\IviUpgrade.smali`: 상수(`PROP_KEY_UPGRADE_DOWN`, `PROP_KEY_UPGRADE_ENGMODE`, `PROP_KEY_UPGRADE_INTEGRITY`, `ACTION_SET_UPGRADE_STATE` 등)

### 7.4 사용/생성된 분석 스크립트 (모두 `C:\Users\sunwoo\AppData\Local\Temp\opencode\stinger\`)
- `ter_fields.py`, `Fnv2.java`/`Fnv2.class`, `parse_records.py`, `ver_check.py`, `ver_check2.py`, `parse_keys2.py`
- `updis2.py`, `up_callers6.py`, `up_callers7.py`, `recdis3.py`, `rec_xrefs5.py`, `rec_xrefs_proper.py`, `rec_rawrefs3.py`, `rec_callers_build.py`
- `boot_kernel_scan.py`, `reco_kernel_scan.py`, `kernel_ctx.py`, `find_ncm0.py`, `chk_wifi2.py`
- 추출물: `lgk_out\upgrade.lgk.decrypted`, `lgk_out\extracted\SYST_system_ext4\fs\`, `recovery_ramdisk\`, `ramdisk2\`, `bootimg\reco_kernel.bin` 등

---

## 8. 미확정/추가 확인 필요 항목
- 실기기에서 수정 LGK 플래싱 및 부팅 검증(정적 분석만 수행).
- NCM-over-USB(PC-유닛) TCP ADB의 실제 동작: PC의 CDC-NCM 바인딩, 유닛 `ncm0` IP 유지 시 CarPlay 간섭 여부, `iap2,ncm` 상태에서 adbd TCP 리스너 유지, `eth0`의 물리적 연결처.
- `H.aO()` 실행 타이밍 대비 `/data/ATSON` 생성 시점(부팅 초기 서비스로 보장 필요).
- `upgrade.lgk` 파티션 크기 변경 시 main header/레코드 offset 호환성(가급적 크기 유지 권장).
- `Stinger_Navigation.ver` 소비 주체(navi 앱/별도 도구) 미확정(다만 upgrade_parser/recovery는 미참조).
