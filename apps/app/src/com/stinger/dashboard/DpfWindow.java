package com.stinger.dashboard;

import android.app.ActivityManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PixelFormat;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;

import com.stinger.dashboard.core.Fmt;
import com.stinger.dashboard.core.Model;
import com.stinger.dashboard.core.State;

import java.util.List;
import java.util.Locale;

/** 내비와 CarPlay 위의 작은 DPF 창. 누르면 대시보드를 열고, 끌면 옮긴다. 두 화면의 위치는 따로 기억한다.
 *  DPF 값이 아직 없으면 같은 자리에 스팅어 아이콘만 띄워 대시보드로 돌아오는 입구로 쓴다. */
final class DpfWindow extends View {
    static final int W = 184, H = 72, ICON = 72;
    private static final int TOP_BAR = 55, EDGE = 4, SLOP = 12;

    private final Core core;
    private final WindowManager wm;
    private final ActivityManager am;
    private final WindowManager.LayoutParams lp;
    private final Gx g = new Gx();
    private final Paint iconPaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Path clip = new Path();
    private final RectF dst = new RectF();
    private Bitmap badge;
    private boolean added, projection, drag, down, icon;
    private float downX, downY;
    private int fromX, fromY;
    private String drawn = "";
    private long failAt = -1;

    DpfWindow(Context c) {
        super(c);
        core = Core.get(c);
        wm = (WindowManager) c.getSystemService(Context.WINDOW_SERVICE);
        am = (ActivityManager) c.getSystemService(Context.ACTIVITY_SERVICE);
        lp = new WindowManager.LayoutParams(W, H, WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT);
        lp.gravity = Gravity.TOP | Gravity.LEFT;
        setContentDescription("대시보드 열기");
        try {
            java.io.InputStream in = c.getAssets().open("stinger_badge.png");
            try {
                badge = BitmapFactory.decodeStream(in);
            } finally {
                in.close();
            }
        } catch (Exception e) {
            badge = null;
        }
    }

    private boolean dpfSeen() {
        Model m = core.model;
        return !Double.isNaN(m.shown("soot")) || !Double.isNaN(m.shown("km"))
            || !Double.isNaN(m.shown("dt")) || !Double.isNaN(m.shown("dp"));
    }

    void update() {
        // 대시보드가 화면에 있을 때만 숨긴다. 다른 화면으로 가면 DPF 값이 없을 때는 아이콘으로 대시보드를 다시 연다.
        if (MainActivity.front) {
            hide();
            return;
        }
        boolean ni = !dpfSeen();
        boolean p = isProjection();
        if (ni != icon || p != projection) {
            icon = ni;
            projection = p;
            drag = down = false;
            lp.width = icon ? ICON : W;
            lp.height = icon ? ICON : H;
            place();
            if (added) wm.updateViewLayout(this, lp);
        }
        if (!added) {
            long now = SystemClock.elapsedRealtime();
            if (failAt >= 0 && now - failAt < 10000) return;
            place();
            try {
                wm.addView(this, lp);
                added = true;
            } catch (RuntimeException e) {
                failAt = now;
                Log.w("StingerDash", "window", e);
                return;
            }
        }
        String s = content();
        if (!s.equals(drawn)) invalidate();
    }

    void hide() {
        if (!added) return;
        added = false;
        down = drag = false;
        wm.removeView(this);
    }

    /** 전체 화면을 쓰는 폰 화면이 앞에 있는지. */
    @SuppressWarnings("deprecation")
    private boolean isProjection() {
        try {
            List<ActivityManager.RunningTaskInfo> t = am.getRunningTasks(1);
            if (t == null || t.isEmpty() || t.get(0).topActivity == null) return false;
            String n = t.get(0).topActivity.flattenToString().toLowerCase(Locale.US);
            return n.contains("carplay") || n.startsWith("com.lge.auto.app/");
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void place() {
        State s = core.model.s;
        move(projection ? s.cpX : s.naviX, projection ? s.cpY : s.naviY);
    }

    private void move(int x, int y) {
        int w = getResources().getDisplayMetrics().widthPixels, h = getResources().getDisplayMetrics().heightPixels;
        lp.x = Math.max(EDGE, Math.min(w - EDGE - lp.width, x));
        lp.y = Math.max((projection ? 0 : TOP_BAR) + EDGE, Math.min(h - EDGE - lp.height, y));
        if (added) wm.updateViewLayout(this, lp);
    }

    private String content() {
        Model m = core.model;
        return (icon ? "i|" : "d|") + m.text("soot") + "|" + m.dim("soot") + "|" + m.cfg.get("soot").ok + "|" + m.shown("regen") + "|" + m.text("km");
    }

    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(lp.width, lp.height);
    }

    @Override protected void onDraw(Canvas c) {
        drawn = content();
        if (icon) {
            if (badge == null) {
                c.drawColor(0x00000000);
                g.c = c;
                g.rect(0, 0, ICON, ICON, ICON / 2f, Gx.INK);
                g.text("S", ICON / 2f, ICON * .65f, 38, Gx.DARK, true, Gx.CENTER, ICON - 10);
                return;
            }
            int sz = Math.min(getWidth(), getHeight());
            float ox = (getWidth() - sz) / 2f, oy = (getHeight() - sz) / 2f;
            clip.reset();
            clip.addCircle(ox + sz / 2f, oy + sz / 2f, sz / 2f - 1, Path.Direction.CW);
            c.save();
            c.clipPath(clip);
            dst.set(ox, oy, ox + sz, oy + sz);
            c.drawBitmap(badge, null, dst, iconPaint);
            c.restore();
            return;
        }
        g.c = c;
        paint(g, core.model, 0, 0, core.model.text("soot"), core.model.cfg.get("soot").ok, core.model.dim("soot"), core.model.shown("regen") > .5, core.model.text("km"), 0xf0);
    }

    /** 값 수정 화면의 미리보기도 같은 그림을 쓴다. */
    static void paint(Gx g, Model m, float x, float y, String soot, boolean ok, boolean dim, boolean regen, String km, int alpha) {
        g.rect(x, y, W, H, 8, regen ? Gx.WARN : 0xff8d8b85);
        g.rect(x + 2, y + 2, W - 4, H - 4, 6, alpha << 24 | Gx.PANEL & 0xffffff);
        g.text(ok || m.cfg.get("soot").src.equals("off") ? "DPF 잔량" : "DPF 확인 전", x + 12, y + 25, 16, Gx.SOFT, false, 0, 90);
        g.val(soot, "g", x + W - 12, y + 27, 24, 16, ok && !dim ? Gx.INK : Gx.DIM, 2, 84);
        if (regen) {
            g.rect(x + 2, y + 36, W - 4, H - 38, 6, Gx.WARN);
            g.rect(x + 2, y + 36, W - 4, 12, 0, Gx.WARN);
            g.text("▲ 재생 중", x + W / 2f, y + 59, 18, 0xff1d1503, true, 1, W - 20);
        } else {
            g.text("재생 후", x + 12, y + 58, 16, Gx.SOFT, false, 0, 90);
            g.val(km, "km", x + W - 12, y + 60, 24, 16, Gx.INK, 2, 100);
        }
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        switch (e.getAction()) {
            case MotionEvent.ACTION_DOWN:
                down = true;
                drag = false;
                downX = e.getRawX();
                downY = e.getRawY();
                fromX = lp.x;
                fromY = lp.y;
                return true;
            case MotionEvent.ACTION_MOVE: {
                if (!down) return true;
                float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                if (!drag && Math.abs(dx) < SLOP && Math.abs(dy) < SLOP) return true;
                drag = true;
                move(fromX + Math.round(dx), fromY + Math.round(dy));
                return true;
            }
            case MotionEvent.ACTION_UP:
                if (!down) return true;
                down = false;
                if (drag) {
                    State s = core.model.s;
                    if (projection) {
                        s.cpX = lp.x;
                        s.cpY = lp.y;
                    } else {
                        s.naviX = lp.x;
                        s.naviY = lp.y;
                    }
                    core.model.save = true;
                } else {
                    Context c = getContext();
                    c.startActivity(new Intent(c, MainActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                }
                return true;
            default:
                down = drag = false;
                return true;
        }
    }
}
