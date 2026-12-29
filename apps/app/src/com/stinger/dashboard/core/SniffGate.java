package com.stinger.dashboard.core;

/**
 * 같은 OBD 버스에 다른 진단기가 있을 때 "능동 폴링 ↔ 엿듣기(ATMA)"를 오가는 규칙.
 *
 * 능동 응답에 남의 응답이 섞이면(foreign) 곧바로 엿듣기로 들어가 우리 요청을 멈춘다.
 * 엿듣는 동안 다른 진단기의 OBD 요청/응답이 보이는 한 계속 엿듣기만 하고,
 * 그 통신이 QUIET_MS(10초) 동안 끊기면 ATMA를 빠져나와 능동 요청을 한 번 보내 본다.
 * 한 번 보낸 요청에 또 남의 응답이 섞이면 엿듣기로 돌아가고, 다음 조용함 기준을 2배씩 늘린다(최대 60초).
 * 부딪힘 없이 RESET_MS(30초)를 넘기면 단계를 0으로 되돌린다.
 *
 * Android/Bluetooth/ELM I/O와 분리해 PC에서 가상 시계로 시험한다. ObdLink가 이 규칙을 실행한다.
 */
public final class SniffGate {
    /** 다른 OBD 통신이 끊긴 뒤 이만큼 조용해야 다시 능동 요청을 한 번 보낸다. */
    public static final long QUIET_MS = 10000;
    /** 재시도가 또 부딪히면 조용함을 기다리는 시간을 2배씩 늘린다(최대). */
    public static final long QUIET_MAX_MS = 60000;
    /** 재개한 뒤 이 안에 또 부딪히면 연속 충돌로 본다. */
    public static final long HOLD_MS = 15000;
    /** 부딪힘 없이 이만큼 능동 폴링을 이어 가면 백오프 단계를 0으로 되돌린다. */
    public static final long RESET_MS = 30000;

    private boolean sniffing, bumped;
    private int level;
    private long sniffAt, lastObdAt, retryAt, activeAt;

    public SniffGate() {
        reset();
    }

    /** 연결이 끊기거나 새로 맺어질 때. */
    public void reset() {
        sniffing = false;
        bumped = false;
        level = 0;
        sniffAt = lastObdAt = retryAt = 0;
        activeAt = Long.MIN_VALUE / 4;
    }

    public boolean sniffing() {
        return sniffing;
    }

    /** 연속 충돌 단계. 0=기본 10초, 1=20초, 2=40초, 3=60초. */
    public int level() {
        return level;
    }

    /** 지금 단계에서 필요한 조용한 시간. */
    public long quiet() {
        return Math.min(QUIET_MAX_MS, QUIET_MS << Math.min(level, 3));
    }

    public long sniffAt() {
        return sniffAt;
    }

    public long lastObdAt() {
        return lastObdAt;
    }

    /** 엿듣기 중일 때, ATMA를 빠져나와 다시 능동 요청을 보내도 되는 시각. */
    public long retryAt() {
        return sniffing ? retryAt : 0;
    }

    /**
     * 능동 응답에 다른 진단기 응답이 섞였을 때 부른다. 지금부터 엿듣기로 들어간다.
     * 재개한 지 HOLD_MS 안에 또 부딪히면 백오프 단계를 하나 올린다.
     */
    public void foreign(long now) {
        if (sniffing) {
            // 이미 엿듣는 중이면 같은 충돌을 다시 세지 않고 조용함 타이머만 늦춘다
            lastObdAt = now;
            retryAt = now + quiet();
            return;
        }
        sniffing = true;
        sniffAt = now;
        lastObdAt = now;
        bumped = now - activeAt <= HOLD_MS;
        if (bumped) level = Math.min(level + 1, 3);
        retryAt = now + quiet();
    }

    /** ATMA에서 읽은 줄 하나. obdActivity가 참이면 다른 진단기의 OBD 요청/응답이었다는 뜻이다. */
    public void line(long now, boolean obdActivity) {
        if (!sniffing || !obdActivity) return;
        lastObdAt = now;
        retryAt = now + quiet();
    }

    /** 진단용 원문 엿보기처럼 ATMA를 잠시 더 붙잡을 때. 다른 OBD 통신을 본 것과 같이 재시도 시각을 미룬다. */
    public void hold(long now) {
        if (!sniffing) return;
        lastObdAt = now;
        retryAt = now + quiet();
    }

    /** 시간 흐름을 알려 준다. true면 이제 ATMA를 빠져나와 능동 요청을 한 번 보내 볼 때다. */
    public boolean due(long now) {
        if (!sniffing) {
            if (level > 0 && now - activeAt >= RESET_MS) level = 0;
            return false;
        }
        return now >= retryAt;
    }

    /** ATMA를 빠져나와 능동 모드로 돌아간다. */
    public void resume(long now) {
        sniffing = false;
        bumped = false;
        activeAt = now;
    }

    /** 엿듣기를 시작하지 못했거나 그만둘 때. 능동 모드로 돌아가고 단계는 올린다. */
    public void abort(long now) {
        if (sniffing && !bumped) level = Math.min(level + 1, 3); // foreign()가 이미 올린 경우 두 번 올리지 않는다
        sniffing = false;
        bumped = false;
        activeAt = now;
    }
}
