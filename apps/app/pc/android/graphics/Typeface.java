package android.graphics;
import java.awt.Font;
import java.io.File;
/** 내비 펌웨어의 글꼴. 4.2는 system_fonts.xml의 첫 글꼴(NewHDR/NewHDB)을 기본으로 쓰고, 없는 글자는 fallback_fonts.xml 순서로 찾는다. */
public class Typeface {
    static Font f(String n) { try { return Font.createFont(Font.TRUETYPE_FONT, new File(System.getProperty("fonts"), n)); } catch (Exception e) { throw new RuntimeException(e); } }
    static final Font[] MORE = {f("DroidSansDevanagari-Regular.ttf"), f("DroidSansTamil-Regular.ttf"), f("AndroidEmoji.ttf"), f("DroidSansFallback.ttf")};
    public static final Typeface DEFAULT = new Typeface("NewHDR_AVN.ttf"), DEFAULT_BOLD = new Typeface("NewHDB_AVN.ttf"), MONOSPACE = new Typeface("DroidSansMono.ttf");
    public static final java.util.TreeSet<String> missing = new java.util.TreeSet<String>();
    final Font[] a;
    Typeface(String n) { a = new Font[] {f(n), MORE[0], MORE[1], MORE[2], MORE[3]}; }
    Font of(char c) { for (Font x : a) if (x.canDisplay(c)) return x; missing.add(c + " U+" + Integer.toHexString(c)); return a[0]; }
}
