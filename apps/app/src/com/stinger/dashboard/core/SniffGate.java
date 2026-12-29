package com.stinger.dashboard.core;

/**
 * v3.4.3 공존 규칙: 다른 OBD 진단기(몬스터게이지 등)와 같은 버스를 쓸 때
 * 우리 앱이 CAN 프레임을 보내지 않도록 능동 폴링과 무송신 엿보기를 관리한다.
 *
 * - 연결 직후(능동 요청 전)와 능동 폴링 중 주기적으로 짧게 ATMA로 엿본다.
 *   시동 직후 3분 동안은 4초마다 600ms, 그 뒤에는 15초마다 600ms.
 *   (몬스터게이지 앱은 시동 후 약 1분 뒤 OBD 감시를 시작하므로 초기 3분을 촘촘히 본다.)
 * - 엿보기 중 다른 진단기의 OBD 요청(또는 OBD 응답 2줄 이상)이 보이면 그 연결에서는
 *   능동 폴링으로 돌아가지 않고 계속 ATMA로만 엿듣는다(무송신, 재시도 없음).
 * - 능동 응답에 남의 응답이 섞여도(foreign) 즉시 같은 무송신 엿듣기로 고정한다.
 * - ATCFC0 거부/ATMA 실패로 엿듣기를 할 수 없으면, 다른 진단기가 확인된 뒤에는
 *   능동 요청을 멈추고 조용히 있는다(SILENT).
 *
 * Android/Bluetooth/ELM I/O와 분리해 PC에서 가상 시계로 시험한다. ObdLink가 이 규칙을 실행한다.
 */
public final class SniffGate {
    public static final int ACTIVE = 0, CHECK = 1, SNIFF = 2, SILENT = 3;
    /** 무송신 엿보기 한 번의 길이. */
    public static final long CHECK_MS = 600;
    /** 시동 직후 이 시간까지는 엿보기를 자주 한다. */
    public static final long EARLY_MS = 180000;
    /** 초기 엿보기 주기(시작 시각 기준). */
    public static final long EARLY_EVERY_MS = 4000;
    /** 초기 이후 엿보기 주기. */
    public static final long EVERY_MS = 15000;

    private int state;
    private long startedAt, checkAt, checkUntil, nextCheckAt, sniffAt;

    public SniffGate() {
        reset();
    }

    /** 연결이 새로 맺어지거나 끊길 때. */
    public void reset() {
        state = ACTIVE;
        startedAt = 0;
        checkAt = 0;
        checkUntil = 0;
        nextCheckAt = Long.MAX_VALUE / 4;
        sniffAt = 0;
    }

    public int state() {
        return state;
    }

    /** 이 연결에서 엿듣기 고정 상태인가(능동 요청 금지). */
    public boolean sniffing() {
        return state == SNIFF;
    }

    /** 지금 무송신 엿보기 창 안인가. */
    public boolean checking() {
        return state == CHECK;
    }

    /** 엿듣기를 할 수 없어 요청도 엿듣기도 하지 않는가. */
    public boolean silent() {
        return state == SILENT;
    }

    public long startedAt() {
        return startedAt;
    }

    public long checkAt() {
        return checkAt;
    }

    public long checkUntil() {
        return checkUntil;
    }

    public long nextCheckAt() {
        return nextCheckAt;
    }

    public long sniffAt() {
        return sniffAt;
    }

    /** 현재 시점의 엿보기 주기. */
    public long interval(long now) {
        return startedAt > 0 && now - startedAt < EARLY_MS ? EARLY_EVERY_MS : EVERY_MS;
    }

    /** 연결 직후(능동 요청 전) 또는 주기 확인 때 엿보기를 시작한다. */
    public void beginCheck(long now) {
        if (state != ACTIVE) return;
        if (startedAt == 0) startedAt = now;
        state = CHECK;
        checkAt = now;
        checkUntil = now + CHECK_MS;
    }

    /** 능동 폴링 중 주기 엿보기 시각이 됐는가. */
    public boolean checkDue(long now) {
        return state == ACTIVE && now >= nextCheckAt;
    }

    /**
     * 엿보기 중 다른 진단기 활동을 봤다.
     * true면 이번 호출로 엿듣기 고정(SNIFF)으로 바뀌었다는 뜻이다.
     */
    public boolean checkActivity(long now) {
        if (state != CHECK) return false;
        state = SNIFF;
        sniffAt = now;
        return true;
    }

    /** 엿보기 창을 아무 활동 없이 끝냈다. 능동으로 돌아가고 다음 확인 시각을 잡는다. */
    public void checkDone(long now) {
        if (state != CHECK) return;
        state = ACTIVE;
        nextCheckAt = now + interval(now);
    }

    /** 능동 응답에 다른 진단기 응답이 섞였다. 이 연결에서는 엿듣기 고정(재시도 없음). */
    public void foreign(long now) {
        if (state == SILENT || state == SNIFF) return;
        state = SNIFF;
        sniffAt = now;
    }

    /** ATCFC0 거부 등으로 엿듣기가 불가능할 때. 능동 요청도 보내지 않는다. */
    public void silence() {
        state = SILENT;
    }
}
