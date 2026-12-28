package com.stinger.dashboard;

import android.content.Context;
import android.graphics.Canvas;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.View;

/** 대시보드 화면 전체. 0.25초(4fps)마다 다시 그린다. 값은 0.25초 틱과 0.3~0.9초 OBD 폴링으로 바뀌므로 그보다 자주 그릴 필요가 없다.
 *  막대의 부드러움은 Ui가 실제 경과 시간(dt)으로 계산해 4fps에서도 같은 속도로 움직인다. */
final class DashView extends View {
    private static final long FRAME_MS = 250, HOLD_MS = 450, REPEAT_MS = 110, QUIET_MS = 350;

    private final Ui ui;
    private final Gx g = new Gx();
    private boolean run;
    private String press;
    private float scale = 1, offX, offY;
    private long quiet;

    /** 다음 그리기는 언제나 하나만 예약한다. 만질 때마다 하나씩 늘면 초당 60번까지 그리게 된다. */
    private final Runnable next = new Runnable() {
        @Override public void run() {
            invalidate();
        }
    };

    DashView(Context c, Core core) {
        super(c);
        ui = new Ui(core, this);
        setBackgroundColor(Gx.BG);
    }

    void run(boolean on) {
        run = on;
        if (on) invalidate();
        else {
            press = null;
            removeCallbacks(repeat);
            removeCallbacks(next);
        }
    }

    boolean back() {
        invalidate();
        return ui.back();
    }

    @Override protected void onDraw(Canvas c) {
        scale = Math.min(getWidth() / (float) Ui.W, getHeight() / (float) Ui.H);
        offX = (getWidth() - Ui.W * scale) / 2;
        offY = getHeight() - Ui.H * scale;
        c.save();
        c.translate(offX, offY);
        c.scale(scale, scale);
        g.c = c;
        ui.draw(g, press);
        c.restore();
        removeCallbacks(next);
        if (run) postDelayed(next, FRAME_MS);
    }

    private String at(MotionEvent e) {
        return ui.hit((e.getX() - offX) / scale, (e.getY() - offY) / scale);
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                // 화면이 막 바뀌었으면 두 번 누른 것이 새 화면의 단추로 가지 않게 한다
                press = SystemClock.elapsedRealtime() < quiet ? null : at(e);
                held = false;
                removeCallbacks(repeat);
                if (press != null && Ui.repeats(press)) postDelayed(repeat, HOLD_MS);
                break;
            case MotionEvent.ACTION_MOVE:
                if (press != null && !press.equals(at(e))) {
                    press = null;
                    removeCallbacks(repeat);
                }
                break;
            case MotionEvent.ACTION_UP: {
                removeCallbacks(repeat);
                String a = press;
                press = null;
                // 손을 떼는 사이에 단추가 없어졌으면 누르지 않은 것으로 본다
                if (a != null && !held && a.equals(at(e))) {
                    int was = ui.layer();
                    ui.act(a);
                    if (ui.layer() != was) quiet = SystemClock.elapsedRealtime() + QUIET_MS;
                }
                held = false;
                break;
            }
            default:
                press = null;
                held = false;
                removeCallbacks(repeat);
        }
        invalidate();
        return true;
    }

    private boolean held;

    /** −와 +는 누르고 있으면 계속 바뀐다. */
    private final Runnable repeat = new Runnable() {
        @Override public void run() {
            if (press == null || !ui.has(press)) return;
            held = true;
            ui.act(press);
            invalidate();
            postDelayed(this, REPEAT_MS);
        }
    };
}
