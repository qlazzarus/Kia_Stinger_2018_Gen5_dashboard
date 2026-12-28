# ROM 구조 · 빌드 · 검증

## 1. `upgrade.lgk` 컨테이너 요약

- 파일 = AES-128-CTR 암호문 본문(`filesize − 2052` B) + 파일 끝 **2052(0x804) B `TERJ` 헤더**
- TER 헤더 키 재료: `+0x004`(seed2), `+0x204`(seed1), `+0x404`(선택자 %1000)
- FNV-1a 32bit 저장 슬롯: `TER + 0x40a + (TER[0x404] % 1000)` = **`TER+0x7bd`**
- 복호화 평문: offset 0 `"UPGRADE"` + offset 7 `"TEST"`/`"MASS"` + 0x191 B main header,
  이어서 14 B 레코드 헤더(`tag|imgid|flags|partoffs|size`) + body 8개
  (RECO, BOOT, BIMG, SYST, SNAP, SSNP, VTTS, MICO)

### 검증 지점

| 검사 | 위치 | 방식 |
|---|---|---|
| 전체 무결성 | `upgrade_parser` `lpr1_check_teruten_integrity` (`0x3aec`) | 키 없는 FNV-1a 32bit (암호문 본문 전체) vs `TER+0x7bd` |
| 파티션 trailer | recovery `verify_upgradeimage` (`0x2aca4`) | SYST 등 각 파티션 body의 `size−0x20` SHA-256 vs 마지막 0x20 B |
| `.ver` | PC/차량 매니페스트 | `upgrade.lgk` CRC32·크기 |
| RSA 서명 | recovery OTA `update.zip` 경로만 (`/res/keys`) | **LGK 경로에는 없음** |

상세 분석: [`RESEARCH.md`](RESEARCH.md)

## 2. ROM V1 변경점

SYST 파티션만 수정:

1. `/system/bin/changebootpart.sh` (1412 B, 순정과 동일 크기 in-place 교체)
   - 맨 앞에 백그라운드 블록 추가: `/storage/sdcard1/stinger_hook.sh` 최대 30초 대기 →
     있으면 `/system/bin/sh`로 실행, 없으면 순정 host/CarPlay 복원
   - 순정 자동모드 로직 원문 보존(공백만 압축)
   - ext4 block size 4096, metadata_csum 없음, 동일 블록 내 내용 교체 → 메타데이터 무변경
2. SYST SHA-256 trailer(마지막 0x20 B) 재계산
3. TER FNV-1a 슬롯(`TER+0x7bd`) 4 B 갱신
4. `Stinger_Navigation.ver` 2행 CRC32 갱신

그 외 7개 파티션·부팅 이미지·커널·복구·부트로더·버전/지문/파일 크기는 순정과 동일.

## 3. 빌드

### 3.1 일반 사용자용 (Windows PowerShell, 권장)

필요한 것: **Windows PowerShell 5.1**(Windows 10/11 기본 내장), 본인 순정 `upgrade.lgk` + `Stinger_Navigation.ver`.
Python/JDK/외부 복호화 도구는 필요 없습니다. 빌더가 내부에서 AES-128-CTR 복호화, SYST SHA-256,
FNV-1a, CRC32를 직접 계산합니다.

```powershell
powershell -NoProfile -ExecutionPolicy Bypass -File .\rom\build\Build-Rom.ps1 `
  -StockLgk "D:\stock\upgrade.lgk" `
  -StockVer "D:\stock\Stinger_Navigation.ver" `
  -OutDir ".\Stinger_SD_build"
```

- 입력 검증: 파일 크기(`1206704697`), SHA-256(`95ca9a38d29487596d9f5a6be8774d0d624e0ac6db5c7d86fb50557add027e50`),
  `.ver` 1·2행이 순정 `CK.KOR.SOP.061.250114.STD_M`과 일치해야 진행. (다르면 오류, `-Force`로만 무시)
- 출력: `upgrade.lgk`, `Stinger_Navigation.ver`, `stinger_hook.sh`(기본 v2), `BUILD_INFO.txt`
- 기본 `changebootpart.sh`/`stinger_hook_v2.sh` 사용 시 **테스트된 V1 ROM과 바이트 단위 동일**
  (`upgrade.lgk SHA-256 384770f518aa20e1a92a74a4914b33648eaa98a4e4a65df8c49cce57e5872347`)
- 옵션: `-ChangeBootPart <path>`(정확히 1412 B), `-Hook <path>`(SD 훅), `-Force`
- SD 훅 수정만으로 ADB/앱 설치/실행 로직을 바꿀 수 있으므로, 일반적으로는 ROM을 다시 빌드할
  필요가 없습니다.

### 3.2 개발자/레거시 Python 스크립트

`rom/build/build_rom_v1.py`는 다음 입력을 사용합니다(로컬 환경 경로는 스크립트 상단에서 수정).

- 순정 `upgrade.lgk`
- 순정 `Stinger_Navigation.ver`
- 순정 `upgrade.lgk` 복호화 평문 (`lgk_unpacker` 등으로 추출)
- 추출된 순정 `/bin/changebootpart.sh` (원본 검증용)

```powershell
python rom\build\build_rom_v1.py
```

동작:
1. `changebootpart.sh` 1412 B 스텁 생성(부족분 주석 패딩)
2. SYST trailer 계산, 암호문에 XOR diff 패치(CTR 스트림 특성 이용)
3. `FnvTool.java`로 새 암호문 본문 FNV-1a 계산 → `TER+0x7bd` 기록
4. `.ver` 2행 CRC32 갱신, `stinger_hook.sh` 복사, `MANIFEST.json` 출력

필요 도구: Python 3.12, `java`/`javac` (JDK), `busybox`는 기기용.

## 4. PC 검증 (필수)

빌드 후 반드시:

- `lgk_unpacker --no-extract build\upgrade.lgk`로 재복호화 → 8개 파티션 구조/크기 확인
- 순정 평문과 비교: 차이가 `changebootpart.sh` 영역 + SYST trailer 32 B뿐인지
- `SHA-256(SYST body[:-0x20]) == SYST trailer`
- `FNV1a(ciphertext[0:size−0x804]) == TER+0x7bd`
- TER 헤더 차이가 `0x7bd` 4바이트뿐인지
- `.ver` 2행 CRC32 == `zlib.crc32(upgrade.lgk)` (signed int32), 크기 일치

V1 빌드 검증 값: [`../rom/build/MANIFEST_V1.json`](../rom/build/MANIFEST_V1.json), [`../VALIDATION.json`](../VALIDATION.json)

## 5. SD 훅

- `rom/build/stinger_hook.sh` (v1): ADB 스위치만
- `rom/build/stinger_hook_v2.sh` (v2): ADB 스위치 + `dashboard.apk` 자동 설치/실행
- SD 루트(`/storage/sdcard1`)에 두며, ROM의 `changebootpart.sh`가 부팅 시 실행합니다.
- 로직/앱 버전 변경 시 **재플래시 없이 SD의 훅/APK만 교체**하면 됩니다.

## 6. 주의

- `build_rom_v1.py`의 기본 경로는 개발자 로컬 경로로 되어 있으니, 다른 환경에서는 수정해서 쓰세요.
- 순정 펌웨어/`.ver`/추출 평문은 절대 커밋하지 마세요(`.gitignore` 참고).
