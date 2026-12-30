package com.stinger.dashboard.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ELM327에 보내는 진단 요청(읽기 전용 서비스 01과 22) 목록.
 * 요청마다 Model.frames에서 쓰는 가짜 번호(key)가 있고, Src가 이 번호로 값을 찾는다.
 * 번호는 CAN 번호(0x000~0x7FF)나 LG 메시지 번호(0x8xxx)와 겹치지 않게 0x10000/0x22xxxx 대역을 쓴다.
 */
public final class Obd {
    public static final int H_ECM = 0x7E0, H_TCU = 0x7E1, H_TPMS = 0x7A0, H_CLU = 0x7C6;

    /** 키: 서비스 01은 0x10000 | PID, 서비스 22는 0x220000 | DID. */
    public static final int RPM = 0x10000 | 0x0C, COOL = 0x10000 | 0x05, MAP = 0x10000 | 0x0B,
        MAF = 0x10000 | 0x10, BARO_STD = 0x10000 | 0x33,
        FLOW = 0x10000 | 0x5E, VOLT = 0x10000 | 0x42,
        ATF = 0x220000 | 0x01A0, SOOT = 0x220000 | 0xED94, DPF = 0x220000 | 0xE0F1,
        SINCE = 0x220000 | 0xED03, BAT = 0x220000 | 0xED27, TPMS_REQ = 0x220000 | 0xC00B,
        FUEL = 0x220000 | 0xB002, BARO = 0x220000 | 0xED01, SULFUR = 0x220000 | 0xED29,
        CRANK = 0x220000 | 0xED05, EOT = 0x220000 | 0xE001;

    /** 엔진 OBD 표준 PID(v2.8). 지원 비트맵(0100/0120/0140/0160)에 지원으로 나온 값 중 화면·기록에 쓰는 것. */
    public static final int LOAD = 0x10000 | 0x04, THR = 0x10000 | 0x11, PEDAL = 0x10000 | 0x49,
        RAIL = 0x10000 | 0x59, OIL = 0x10000 | 0x5C, INJ = 0x10000 | 0x5D,
        TQ = 0x10000 | 0x62, TURBO = 0x10000 | 0x74, EGT = 0x10000 | 0x78, CAT = 0x10000 | 0x3C;

    public static final class Req {
        public final int key, hdr, sid, id;
        public final String cmd;
        public final boolean fast;
        public final long every;
        /** 느린 요청끼리 겹칠 때 먼저 묻는 순위(클수록 먼저). 지금 등록된 요청은 모두 0이라 오래된 순이다. */
        public final int prio;

        Req(int key, int hdr, int sid, int id, String cmd, boolean fast, long every, int prio) {
            this.key = key;
            this.hdr = hdr;
            this.sid = sid;
            this.id = id;
            this.cmd = cmd;
            this.fast = fast;
            this.every = every;
            this.prio = prio;
        }

        /** Poll이 부릅니다. */
        public boolean fast() {
            return fast;
        }
    }

    public static final Map<Integer, Req> ALL = new LinkedHashMap<Integer, Req>();

    private static Req add(int hdr, int sid, int id, boolean fast, long every) {
        return add(hdr, sid, id, fast, every, 0);
    }

    private static Req add(int hdr, int sid, int id, boolean fast, long every, int prio) {
        String cmd = hex2(sid) + (sid == 1 ? hex2(id) : hex4(id));
        int key = (sid == 1 ? 0x10000 : 0x220000) | id;
        Req r = new Req(key, hdr, sid, id, cmd, fast, every, prio);
        ALL.put(key, r);
        return r;
    }

    static {
        // 빠른 값은 바퀴마다 하나씩 묻고, 느린 값은 정해진 간격으로 한 바퀴에 하나씩 끼운다.
        add(H_ECM, 0x01, 0x0C, true, 0);       // 회전수
        add(H_ECM, 0x01, 0x05, false, 10000);  // 냉각수(천천히 변함, v2.0에서 10초)
        add(H_ECM, 0x01, 0x0B, true, 0);       // 흡기 매니폴드 절대압(부스트) kPa
        // MAF는 악셀 개도·부하에 민감하므로 빠른 요청으로 돌린다(v1.8).
        add(H_ECM, 0x01, 0x10, true, 0);       // 공기량(MAF) g/s, 부스트 누설 확인용
        add(H_ECM, 0x01, 0x33, false, 60000);  // 대기압 kPa(부스트 계산용, 010B에서 뺀다. 천천히 변함)
        add(H_ECM, 0x01, 0x5E, true, 0);       // 연료 소모율
        // 미션오일·기어·락업은 느려도 된다고 해서 느린 요청(3초)으로 옮겼다(v1.9). 응답 230ms로 무거워 빠른 순환에서 빼면 이득이 크다.
        add(H_TCU, 0x22, 0x01A0, false, 3000); // 미션오일, 기어, 레버, 락업
        add(H_ECM, 0x22, 0xED94, false, 60000); // DPF 포집량 (천천히 변한다)
        // DPF 온도·차압은 같은 22E0F1 응답에 함께 온다. 차압을 빠르게 보려면 이 요청을 빠른 순환에 넣어야 해서
        // 온도·재생 추정도 같이 빠르게 갱신된다(추가 요청이 아니라서 부하 증가는 없다).
        add(H_ECM, 0x22, 0xE0F1, true, 0);
        add(H_ECM, 0x22, 0xED03, false, 120000);// 재생 후 주행거리, 차압(다른 식). 재생 정보는 매우 천천히
        add(H_ECM, 0x22, 0xED29, false, 60000); // DPF 총 황(Sulfur) 질량 0.15259 mg/raw (OBDb STINGER_DPF_TOT_SULFUR_MASS)
        add(H_ECM, 0x22, 0xED05, false, 30000); // 크랭크 토크 d[30]×600/255 Nm (다른 현대/기아 OBDb 정의, 스팅어 실차 변동 확인)
        add(H_ECM, 0x22, 0xE001, false, 30000); // 엔진 오일 온도 d[34]/1.3333−48 °C (OBDb STINGER_EOT, 2018~2023 지원)
        add(H_ECM, 0x22, 0xED27, false, 30000);// 배터리
        add(H_TPMS, 0x22, 0xC00B, false, 30000); // 타이어 압력·온도(v2.0에서 30초)
        add(H_CLU, 0x22, 0xB002, false, 60000);  // 연료 잔량
        add(H_ECM, 0x22, 0xED01, false, 60000);  // 대기압 대체
        add(H_ECM, 0x01, 0x42, false, 30000);    // 제어기 전압(배터리 전압 대체)

        // 엔진 OBD 표준 PID(v2.8). 2018 스팅어 2.2 디젤의 지원 비트맵(0100 983BA013, 0120 B819A011,
        // 0140 CCD3009D, 0160 EFFFFFF3)에 지원으로 나온 것 중 화면·기록에 쓸 값만 골랐다.
        // 엔진 부하만 빠른 순환에 넣고(부스트·MAF처럼 빨리 변함) 나머지는 느린 요청으로 둔다.
        add(H_ECM, 0x01, 0x04, true, 0);       // 엔진 부하 % (A×100/255)
        add(H_ECM, 0x01, 0x11, false, 30000);  // 스로틀 위치 %
        add(H_ECM, 0x01, 0x49, false, 30000);  // 가속 페달 %
        add(H_ECM, 0x01, 0x59, false, 15000);  // 연료 레일 압력 kPa
        add(H_ECM, 0x01, 0x5C, false, 30000);  // 엔진 오일 온도
        add(H_ECM, 0x01, 0x5D, false, 60000);  // 분사 시점
        add(H_ECM, 0x01, 0x62, false, 30000);  // 실제 엔진 토크 %
        add(H_ECM, 0x01, 0x74, false, 30000);  // 터보 회전수 (A)
        add(H_ECM, 0x01, 0x78, false, 30000);  // 배기가스 온도 (뱅크1 센서1)
        add(H_ECM, 0x01, 0x3C, false, 60000);  // 촉매 온도 (뱅크1 센서1)
    }

    /** 표준 PID 지원 비트맵을 묻는 요청(0100~0160). 쓰는 표준 PID가 0x78까지라 여기(0160)까지 묻는다. */
    public static final int[] SUPPORT_BASES = {0x00, 0x20, 0x40, 0x60};

    public static Req supportProbe(int base) {
        return new Req(0x10000 | base, H_ECM, 0x01, base, "01" + hex2(base), false, 0, 0);
    }

    /** 진단용 배터리 DID 후보 22ECD0. ALL에 넣지 않아 폴링하지 않고, 연결 때 한 번만 물어 원문을 남긴다. */
    public static Req batteryProbe() {
        return new Req(0x220000 | 0xECD0, H_ECM, 0x22, 0xECD0, "22ECD0", false, 0, 0);
    }

    /** pid가 속한 지원 비트맵 요청 번호(0x00, 0x20, …). */
    public static int baseOf(int pid) {
        return ((pid - 1) / 0x20) * 0x20;
    }

    /** 지원 비트맵 답(데이터 4바이트)에서 pid가 지원되는지. */
    public static boolean supports(int base, int pid, byte[] d) {
        if (d == null || d.length < 4 || pid <= base || pid > base + 0x20) return false;
        int off = pid - base - 1;
        return (d[off / 8] & (0x80 >> (off % 8))) != 0;
    }

    public static boolean has(int key) {
        return ALL.containsKey(key);
    }

    public static Req get(int key) {
        return ALL.get(key);
    }

    public static String cmd(int key) {
        Req r = ALL.get(key);
        return r == null ? Integer.toHexString(key).toUpperCase(java.util.Locale.US) : r.cmd;
    }

    private static String hex2(int v) {
        return String.format(java.util.Locale.US, "%02X", v & 255);
    }

    private static String hex4(int v) {
        return String.format(java.util.Locale.US, "%04X", v & 65535);
    }

    private Obd() {}
}
