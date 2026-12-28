package com.stinger.dashboard;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

/** 화면 색과 그리기 도구. 글자 크기와 자리는 800×480 화면의 픽셀이다. */
final class Gx {
    static final int BG = 0xff0b0c0e, PANEL = 0xff15171a, LINE = 0xff2a2d32, INK = 0xfff4f2ee, DIM = 0xffa19f99, MUTE = 0xff6f6e6a,
        TRACK = 0xff2a2d32, FILL = 0xffd8d4cb, ACCENT = 0xffe23b36, WARN = 0xfff2b13c, VAC = 0xff6db3f2, TRIP = 0xff8fe3b4, LATE = 0xffff6b63,
        CARD = 0xff1e2125, KEY = 0xff23262b, EDGE = 0xff474b52, SOFT = 0xffc4c1ba, DARK = 0xff15171a,
        TRAIL = 0xff365a7e;
    static final int LEFT = 0, CENTER = 1, RIGHT = 2;
    static final String NONE = "—";

    Canvas c;
    private final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.SUBPIXEL_TEXT_FLAG);
    private final RectF r = new RectF();
    private static final Typeface MONO = Typeface.MONOSPACE;

    private void font(float size, boolean bold, boolean mono) {
        p.setTypeface(mono ? MONO : bold ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
        p.setTextSize(size);
        p.setTextAlign(Paint.Align.LEFT);
        p.setStyle(Paint.Style.FILL);
    }

    float width(String s, float size, boolean bold) {
        font(size, bold, false);
        return p.measureText(s);
    }

    void rect(float x, float y, float w, float h, float rad, int col) {
        p.setStyle(Paint.Style.FILL);
        p.setColor(col);
        r.set(x, y, x + w, y + h);
        if (rad > 0) c.drawRoundRect(r, rad, rad, p);
        else c.drawRect(r, p);
    }

    void frame(float x, float y, float w, float h, float rad, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(1);
        p.setColor(col);
        r.set(x + .5f, y + .5f, x + w - .5f, y + h - .5f);
        c.drawRoundRect(r, rad, rad, p);
        p.setStyle(Paint.Style.FILL);
    }

    void path(Path a, float width, int col) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(width);
        p.setColor(col);
        c.drawPath(a, p);
        p.setStyle(Paint.Style.FILL);
    }

    /** y는 글자 밑줄 자리. max보다 넓으면 글자를 줄여 칸을 넘지 않게 한다. 그린 너비를 돌려준다. */
    float text(String s, float x, float y, float size, int col, boolean bold, int align, float max) {
        return text(s, x, y, size, col, bold, align, max, false);
    }

    float mono(String s, float x, float y, float size, int col, boolean bold, int align) {
        return text(s, x, y, size, col, bold, align, 9999, true);
    }

    private float text(String s, float x, float y, float size, int col, boolean bold, int align, float max, boolean mono) {
        font(size, bold, mono);
        float w = p.measureText(s);
        if (w > max) {
            p.setTextSize(size * max / w);
            w = max;
        }
        p.setFakeBoldText(mono && bold);
        p.setColor(col);
        c.drawText(s, align == LEFT ? x : align == CENTER ? x - w / 2 : x - w, y, p);
        p.setFakeBoldText(false);
        return w;
    }

    /** 굵은 값과 옅은 단위. 값이 null이면 "—"만 그린다. */
    float val(String v, String u, float x, float y, float size, float uSize, int col, int align, float max) {
        if (v == null) return text(NONE, x, y, size, MUTE, false, align, max);
        boolean unit = u != null && u.length() > 0;
        float a = width(v, size, true), b = unit ? width(u, uSize, false) + 4 : 0, k = a + b > max ? max / (a + b) : 1;
        a *= k;
        b *= k;
        float l = align == LEFT ? x : align == CENTER ? x - (a + b) / 2 : x - a - b;
        text(v, l, y, size * k, col, true, LEFT, 9999);
        if (unit) text(u, l + a + 4 * k, y, uSize * k, DIM, false, LEFT, 9999);
        return a + b;
    }

    /** 폭에 맞춰 띄어쓰기에서 줄을 바꾼다. 마지막 줄의 y를 돌려준다. */
    float wrap(String s, float x, float y, float size, float line, int col, float max) {
        font(size, false, false);
        StringBuilder b = new StringBuilder();
        for (String w : s.split(" ")) {
            String t = b.length() == 0 ? w : b + " " + w;
            font(size, false, false);
            if (b.length() > 0 && p.measureText(t) > max) {
                text(b.toString(), x, y, size, col, false, LEFT, max);
                y += line;
                b.setLength(0);
                b.append(w);
            } else {
                b.setLength(0);
                b.append(t);
            }
        }
        if (b.length() > 0) text(b.toString(), x, y, size, col, false, LEFT, max);
        return y;
    }
}
