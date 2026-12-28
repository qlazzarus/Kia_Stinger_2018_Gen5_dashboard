import java.io.RandomAccessFile;

public class FnvTool {
    public static void main(String[] args) throws Exception {
        String path = args[0];
        long len = Long.parseLong(args[1]);
        long h = 0x811c9dc5L;
        try (RandomAccessFile f = new RandomAccessFile(path, "r")) {
            byte[] buf = new byte[1 << 20];
            long left = len;
            while (left > 0) {
                int n = f.read(buf, 0, (int) Math.min(buf.length, left));
                if (n <= 0) break;
                for (int i = 0; i < n; i++) {
                    h ^= (buf[i] & 0xffL);
                    h = (h * 0x01000193L) & 0xffffffffL;
                }
                left -= n;
            }
        }
        System.out.printf("%08x%n", h);
    }
}
