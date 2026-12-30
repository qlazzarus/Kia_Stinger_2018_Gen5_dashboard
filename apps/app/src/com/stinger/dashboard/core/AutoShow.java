package com.stinger.dashboard.core;

/**
 * 자동 화면 규칙. 설정 페이지(신호 확인)에서 자동 화면을 켜면
 * 그 뒤 10초 안에 다른 페이지로 이동하거나 10초가 지나면 주행 → DPF → 에코 → 타이어 네 화면을 5초마다 돌아가며 보여 준다.
 * 자동 순환 중에 사용자가 다른 페이지를 고르면 즉시 멈추고 그 페이지를 보여 준다(자동 화면 꺼짐).
 * Android를 쓰지 않아 PC에서 시험한다.
 */
public final class AutoShow {
    /** 설정 페이지에서 자동 화면을 켠 뒤 이만큼(ms) 조작 없이 지나면 시작한다. */
    public static final long IDLE_MS = 10000;
    /** 자동 화면에서 한 페이지를 보여 주는 시간(ms). */
    public static final long STEP_MS = 5000;
    /** 자동 화면이 도는 페이지: 주행(0), DPF(1), 에코(2), 타이어(3). */
    public static final int[] ORDER = {0, 1, 2, 3};
    /** 다음 자동 페이지 규칙(기본: 분석 테마). Ui가 테마별 규칙을 넘긴다. */
    public interface Next {
        int next(int page);
        /** 이 페이지가 이 규칙의 순환 대상인가(기본: 모든 페이지가 대상). */
        default boolean cycles(int page) { return true; }
    }

    private boolean on, active;
    private long lastAct = -1, nextAt;

    public boolean on() {
        return on;
    }

    /** 지금 자동으로 페이지를 넘기고 있는지. */
    public boolean active() {
        return active;
    }

    /** 설정에서 자동 화면을 켜거나 끌 때. 켠 시각부터 10초를 센다. */
    public void set(boolean v, long now) {
        on = v;
        active = false;
        lastAct = now;
        nextAt = 0;
    }

    /**
     * 사용자가 조작을 했을 때(페이지 선택 포함). 자동 순환이 돌고 있었으면 자동 화면을 끈다.
     * 돌려주는 값은 "자동이 돌다가 꺼졌는지"이다. 꺼졌으면 호출한 쪽이 State.autoShow=false로 저장한다.
     */
    public boolean pick(long now) {
        boolean was = active;
        if (active) on = false;
        active = false;
        lastAct = now;
        return was;
    }

    /**
     * 설정 페이지(from=settingsTab)에서 다른 페이지(to)로 나갈 때 부른다.
     * 자동이 켜져 있고 아직 순환 중이 아니면 순환을 시작한다(다음 전환은 5초 뒤). 돌려주는 값은 시작했는지.
     */
    public boolean leave(int from, int to, long now, int settingsTab) {
        if (!on || active || from != settingsTab || to == settingsTab) return false;
        active = true;
        lastAct = now;
        nextAt = now + STEP_MS;
        return true;
    }

    /**
     * 화면을 그릴 때마다 부른다. 돌려주는 값은 보여 줄 탭 번호다.
     * overlay는 수정·숫자판·OBD 목록 같은 창이 열려 있는지. 그런 동안에는 시작하지 않는다.
     *
     * - 설정 페이지: 자동을 켠 뒤 10초가 지나면 주행(첫 페이지)부터 시작한다.
     * - 설정 페이지 밖: 자동이 켜져 있으면(부팅·복귀 등) 곧바로 순환한다.
     */
    public int tick(long now, int tab, int settingsTab, boolean overlay) {
        return tick(now, tab, settingsTab, overlay, null, -1);
    }

    /**
     * 테마별 자동 순환. next가 null이면 기본 ORDER 규칙(분석 테마).
     * first는 설정 페이지에서 10초 뒤 시작할 첫 페이지(-1이면 ORDER[0]).
     */
    public int tick(long now, int tab, int settingsTab, boolean overlay, Next next, int first) {
        if (!on) {
            active = false;
            return tab;
        }
        if (overlay) {
            // 수정 창·숫자판·OBD 목록이 열려 있으면 순환을 멈추고, 닫은 뒤 다시 세도록 기준 시각을 미룬다
            if (lastAct >= 0) lastAct = now;
            if (active) nextAt = now + STEP_MS;
            return tab;
        }
        if (active) {
            if (now < nextAt) return tab;
            nextAt = now + STEP_MS;
            return next == null ? next(tab) : next.next(tab);
        }
        if (tab == settingsTab) {
            if (lastAct >= 0 && now - lastAct >= IDLE_MS) {
                active = true;
                nextAt = now + STEP_MS;
                return first >= 0 ? first : ORDER[0];
            }
            return tab;
        }
        active = true;
        nextAt = now + STEP_MS;
        if (next == null) return cycle(tab) ? tab : ORDER[0];
        // 테마 순환: 지금 페이지가 그 테마의 순환 대상이면 그대로 두고, 아니면 테마의 첫 순환 페이지(first)로 간다.
        return next.cycles(tab) ? tab : (first >= 0 ? first : tab);
    }

    /** 자동 화면이 도는 네 페이지 중 하나인지. */
    public static boolean cycle(int tab) {
        for (int x : ORDER) if (x == tab) return true;
        return false;
    }

    /** 다음에 보여 줄 페이지. 자동 순환 밖의 페이지였다면 첫 페이지(주행)로 간다. */
    public static int next(int tab) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == tab) return ORDER[(i + 1) % ORDER.length];
        return ORDER[0];
    }
}
