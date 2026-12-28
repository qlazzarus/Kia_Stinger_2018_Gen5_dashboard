package com.stinger.dashboard.core;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 값 40개의 목록과 처음 식.
 * 식의 출처: i30-pd-dashboard의 신호 환산식(MIT), 내비 펌웨어의 com.lge.ivi.message 클래스, opendbc,
 * 그리고 스팅어 2.2 디젤에서 Torque Pro로 확인한 Stinger2018_D22_TorquePIDs.csv.
 * OBD 출처가 앞에 있고, OBD가 없거나 응답이 없으면 뒤의 CAN 출처를 쓴다.
 */
public final class Items {
    /** 내비 제어기가 0.5초마다 보내는 상태(PERIODIC_AVN_STATUS): b1의 맨 위 비트가 발전기(엔진), b3이 km/h 속도. */
    public static final int AVN = 0x8610;

    /** LG 메시지 번호 → 차량 신호 번호. 0x5D7을 뺀 0x84xx와 0x86xx는 신호 번호를 몰라 메시지 번호를 그대로 쓴다. */
    public static final int[][] LG = {
        {0x8861, 0x316}, {0x8862, 0x329}, {0x8863, 0x545}, {0x8864, 0x547}, {0x8866, 0x492}, {0x8867, 0x200}, {0x8874, 0x111}, {0x8875, 0x112},
        {0x885C, 0x593}, {0x8860, 0x549}, {0x84D6, 0x5D7}, {0x84D5, 0x84D5}, {0x84D7, 0x84D7}, {0x84ED, 0x84ED},
        {AVN, AVN}, {0x8611, 0x8611}};

    /** 값이 바뀔 때만 오는 신호. 제어기가 살아 있으면 마지막 값이 지금 값이다. */
    public static boolean onChange(int can) {
        return can == 0x5D7 || can == 0x84D5 || can == 0x84D7 || can == 0x84ED;
    }

    /** 화면에는 쓰지 않고 기록만 하는 메시지. 엔진 신호가 안 올 때 다른 신호는 오는지 비교하는 데 쓴다. */
    public static final int[] LISTEN_ONLY = {
        0x8850, 0x8851, 0x8852, 0x8853, 0x8854, 0x8855, 0x8856, 0x8857, 0x8858, 0x885A, 0x885D, 0x885E, 0x885F, 0x8865, 0x886D, 0x886E, 0x886F,
        0x8876, 0x8877, 0x8878, 0x8879, 0x887B, 0x887C};

    public static final String[] GROUPS = {"주행", "연료", "DPF", "타이어", "배터리·기타"};
    public static final Item[][] BY_GROUP;
    public static final Map<String, Item> ALL = new LinkedHashMap<String, Item>();
    public static final double TANK = 60;

    private static Item num(String id, String n, String u, int dec, double lo, double hi, boolean fast, Src... s) {
        return new Item(id, n, u, dec, lo, hi, fast, Item.NUM, s);
    }

    static {
        Obd.Req rpm = Obd.get(Obd.RPM), cool = Obd.get(Obd.COOL), map = Obd.get(Obd.MAP), maf = Obd.get(Obd.MAF),
            flow = Obd.get(Obd.FLOW), volt = Obd.get(Obd.VOLT),
            atf = Obd.get(Obd.ATF), soot = Obd.get(Obd.SOOT), dpf = Obd.get(Obd.DPF),
            since = Obd.get(Obd.SINCE), bat = Obd.get(Obd.BAT), tpms = Obd.get(Obd.TPMS_REQ), fuel = Obd.get(Obd.FUEL),
            baro = Obd.get(Obd.BARO), baroStd = Obd.get(Obd.BARO_STD);
        String[] w = {"앞 왼쪽", "앞 오른쪽", "뒤 왼쪽", "뒤 오른쪽"};
        Item[] tyre = new Item[8];
        for (int i = 0; i < 4; i++) {
            int[] pi = {4, 8, 12, 16}, ti = {5, 9, 13, 17};
            // 22C00B 답은 바퀴마다 [압력, 온도, ?, 상태] 4바이트다. CSV에서 3·4번 온도가 서로 바뀌어 있어 짝에 맞춰 고쳤다.
            tyre[i] = num("tp" + i, w[i] + " 공기압", "psi", 0, 0, 60, false,
                Src.obd(tpms, pi[i], Src.U8, .199098, 0), Src.at(0x593, 2 + i, Src.U8, 1, 0));
            tyre[4 + i] = num("tt" + i, w[i] + " 온도", "°C", 0, -50, 120, false,
                Src.obd(tpms, ti[i], Src.U8, 1, -50));
        }
        BY_GROUP = new Item[][] {
            {
                num("rpm", "회전수", "rpm", 0, 0, 7000, true, Src.obd(rpm, 0, Src.BE16, .25, 0), Src.at(0x316, 2, Src.LE16, .25, 0)),
                num("spd", "속도", "km/h", 0, 0, 260, true, Src.at(AVN, 3, Src.U8, 1, 0), Src.at(0x8611, 1, Src.U8, 1, 0)),
                num("num", "기어 단수", "단", 0, 0, 8, true, Src.obd(atf, 21, Src.U8, 1, 0), Src.at(0x112, 1, Src.LO4, 1, 0)),
                new Item("lev", "변속 레버", "", 0, 0, 3, true, Item.LEVER,
                    Src.at(0x84D7, 0, Src.LO4, 1, 0),
                    Src.obd(atf, 20, Src.U8, 1, 0).map(11, 10, 9, 8),
                    Src.at(0x111, 1, Src.LO4, 1, 0)),
                num("cool", "냉각수", "°C", 0, -40, 150, false, Src.obd(cool, 0, Src.U8, 1, -40), Src.at(0x329, 1, Src.U8, .75, -48)),
                num("atf", "미션오일", "°C", 0, -40, 170, false, Src.obd(atf, 13, Src.U8, 1, -40), Src.at(0x111, 4, Src.U8, 1, -40)),
                num("boost", "부스트", "bar", 2, -1.1, 3, true,
                    Src.obdGauge(map, 0, Src.U8, 10, 0, "OBD 010B 흡기 매니폴드 절대압(kPa×10=hPa)에서 대기압을 빼고 bar로 바꿉니다."),
                    Src.gauge(0x492, 1, Src.U8, 16.78, 256, "0x492a", "0x492 i30식"),
                    Src.fixed(0x492, Src.F_BOOST, 1.322, 0, "0x492b", "0x492 LG식", true, "b2의 위 4비트와 b3을 이어서 읽습니다. i30식과 비교해 맞는 쪽을 씁니다.")),
                new Item("lock", "락업 클러치", "", 0, 0, 1, true, Item.SELECT,
                    Src.obd(atf, 22, Src.BIT4, 1, 0), Src.at(0x111, 7, Src.LO2, 1, 0)).labels("OFF", "ON", "ON인 값")
            }, {
                num("flow", "순간 소모량", "L/h", 1, 0, 60, true, Src.obd(flow, 0, Src.BE16, .05, 0), Src.at(0x200, 0, Src.LE16, .04608, 0)),
                num("used", "총소모량", "L", 1, 0, 99, true, Src.app(Src.A_USED, "순간 소모량을 더함", "시동을 건 뒤 순간 소모량을 계속 더합니다. 계기판과 다르면 순간 소모량의 곱하기를 고칩니다.")),
                num("eco", "시동 후 연비", "km/L", 1, 0, 99.9, true, Src.app(Src.A_ECO, "거리 ÷ 총소모량", "시동 후 주행거리를 총소모량으로 나눕니다. 둘 중 하나가 없으면 —로 나옵니다."),
                    Src.fixed(0x5D7, Src.F_AVG, .1, 0, "0x5D7", "계기판 평균", false, "계기판이 보내는 평균 연비입니다. 시동 후 기준인지 주유 후 기준인지는 실차에서 확인합니다.")),
                num("dist", "주행거리", "km", 1, 0, 9999, true, Src.app(Src.A_DIST, "누적 거리와 속도로 계산", "시동을 건 때의 누적 거리를 뺍니다. 1 km보다 작은 자리는 속도로 채웁니다.")),
                new Item("time", "주행시간", "", 0, 0, 1e9, true, Item.TIME, Src.app(Src.A_TIME, "엔진이 켜진 뒤 시간", "시동을 건 때부터 셉니다. 신호 대기로 엔진이 잠깐 꺼져도 이어서 셉니다.")),
                new Item("left", "남은 연료", "L", 0, 0, 99, false, Item.LEFT,
                    Src.obd(fuel, 4, Src.U8, .5, 0),
                    Src.app(Src.A_LEFT, "넣은 양 − 쓴 양", "주유한 뒤 한 번 넣어 주면, 그다음부터 쓴 만큼 앱이 뺍니다.")),
                num("dte", "주행 가능 거리", "km", 0, 0, 1500, false, Src.fixed(0x5D7, Src.F_DTE, 1, 0)),
                num("odo", "누적 거리", "km", 0, 1, 999999, false, Src.fixed(0x5D7, Src.F_ODO_5D7, 1, 0), Src.fixed(0x84ED, Src.F_ODO_84ED, 1, 0))
            }, {
                num("soot", "DPF 잔량", "g", 1, 0, 99, false, Src.obd(soot, 7, Src.U8, .38824, 0), Src.at(0x492, 4, Src.U8, .625, 0)),
                new Item("regen", "재생 여부", "", 0, 0, 1, false, Item.SELECT,
                    Src.obdFixed(dpf, Src.F_REGEN_TEMP, "OBD 22E0F1 (DPF 550°C 이상)", "OBD 22E0F1의 DPF 온도가 550°C 이상이면 재생 중으로 봅니다."),
                    Src.at(0x492, 5, Src.LO2, 1, 0)).labels("재생 안 함", "재생 중", "재생인 값"),
                new Item("km", "재생 후 주행", "km", 0, 0, 9999, false, Item.SINCE,
                    Src.obd(since, 45, Src.BE24, .256, 0),
                    Src.app(Src.A_SINCE, "누적 거리에서 계산", "마지막 재생이 끝난 때의 누적 거리를 빼서 구합니다. Torque에서 본 거리를 넣으면 거기서부터 이어서 셉니다.")),
                num("dt", "DPF 온도", "°C", 0, 0, 1299, false, Src.obd(dpf, 32, Src.U8, 4.70588, 99)),
                num("dp", "DPF 차압", "hPa", 0, -100, 1100, false,
                    Src.obd(dpf, 31, Src.U8, 4.31373, -100),
                    Src.obd(since, 36, Src.U8, 4.31373, 0)),
                num("iat", "흡기 온도", "°C", 0, -48, 143, false, Src.obd(dpf, 20, Src.U8, .784314, -50), Src.at(0x547, 2, Src.U8, .75, -48)),
                num("maf", "공기량", "g/s", 1, 0, 400, false, Src.obd(maf, 0, Src.BE16, .01, 0))
            },
            tyre,
            {
                num("bv", "배터리 전압", "V", 1, 6, 18.75, false, Src.obd(bat, 7, Src.U8, .05, 6), Src.obd(volt, 0, Src.BE16, .001, 0), Src.fixed(0x549, Src.F_BV, 1, 0)),
                num("ba", "배터리 전류", "A", 1, -327, 327, false, Src.obd(bat, 6, Src.U8, .1, 0), Src.fixed(0x549, Src.F_BA, 1, 0)),
                num("bs", "배터리 잔량", "%", 0, 0, 100, false, Src.obd(bat, 9, Src.U8, 1, 0), Src.fixed(0x549, Src.F_BS, 1, 0)),
                num("bt", "배터리 온도", "°C", 0, -40, 88, false, Src.obd(bat, 8, Src.U8, .5, -40), Src.fixed(0x549, Src.F_BT, 1, 0)),
                num("bh", "배터리 수명", "%", 0, 1, 100, false, Src.obd(bat, 10, Src.U8, 1, 0), Src.at(0x549, 6, Src.LO7, 1, 0)),
                num("bc", "배터리 용량", "Ah", 0, 0, 200, false, Src.obd(bat, 20, Src.U8, 1, 0)),
                num("baro", "대기압", "hPa", 0, 600, 1100, false, Src.obd(baroStd, 0, Src.U8, 10, 0), Src.obd(baro, 9, Src.U8, 13.72549, 0), Src.at(0x545, 0, Src.HI5, 14.3076, 611.92)),
                num("out", "외기온", "°C", 0, -40, 85, false, Src.at(0x84D5, 0, Src.U8, 1, -40))
            }
        };
        for (Item[] g : BY_GROUP) for (Item i : g) ALL.put(i.id, i);
    }

    private Items() {}
}
