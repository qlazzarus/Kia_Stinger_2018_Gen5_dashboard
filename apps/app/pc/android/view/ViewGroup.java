package android.view;
public class ViewGroup extends View {
    public static class LayoutParams {
        public int width, height;
        public LayoutParams(int w, int h) { width = w; height = h; }
        public LayoutParams(android.content.Context c, int w, int h) { width = w; height = h; }
    }
    public ViewGroup(android.content.Context c) { super(c); }
}
