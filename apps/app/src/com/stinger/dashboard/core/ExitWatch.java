package com.stinger.dashboard.core;

/**
 * v3.4(B안): 시동이 켜져 있는 동안 OBD(Bluetooth/USB)가 연결되지 않은 상태가 LIMIT_MS(60초) 이어지면
 * 앱을 끄라고 알려 준다. 연결이 한 번이라도 확인되면 타이머를 지우고, 끊기면 그때부터 다시 60초를 센다.
 * 시동이 꺼져 있거나 알 수 없으면 타이머를 지운다. Android를 쓰지 않아 PC에서 시험한다.
 */
public final class ExitWatch {
    public static final long LIMIT_MS = 60000;

    private long missingSince = -1;

    public void reset() {
        missingSince = -1;
    }

    /** 지금 상태에서 앱을 꺼야 하는지. ign은 IgnWatch.ON/OFF/UNKNOWN, connected는 OBD 연결(엿듣기 포함). */
    public boolean due(int ign, boolean connected, long now) {
        if (ign != IgnWatch.ON || connected) {
            missingSince = -1;
            return false;
        }
        if (missingSince < 0 || now < missingSince) missingSince = now;
        return now - missingSince >= LIMIT_MS;
    }
}
