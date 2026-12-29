package com.stinger.dashboard.core;

/** 하루 한 파일 CSV 이름과 헤더 비교. 하루 파일이 커지거나 헤더가 바뀌면 _2, _3 …으로 넘긴다. */
public final class CsvName {
    private CsvName() {}

    /** day는 yyyyMMdd. n이 1이면 기본 이름, 2 이상이면 _n을 붙인다. */
    public static String drive(String day, int n) {
        return "drive_" + day + (n > 1 ? "_" + n : "") + ".csv";
    }

    public static String sig(String day, int n) {
        return "sig_" + day + (n > 1 ? "_" + n : "") + ".csv";
    }

    /** name이 그 날짜의 prefix 계열 파일이면 번호(기본 1, _2 → 2 …), 아니면 0. */
    public static int number(String name, String prefix, String day) {
        if (name == null) return 0;
        String stem = prefix + day;
        if (!name.startsWith(stem) || !name.endsWith(".csv")) return 0;
        String mid = name.substring(stem.length(), name.length() - 4);
        if (mid.length() == 0) return 1;
        // _1, _2 … _999만 번호로 본다. v3.2 이전의 _HHMMSS(6자리 시각) 파일은 번호가 아니다.
        if (mid.charAt(0) != '_' || mid.length() < 2 || mid.length() > 4) return 0;
        try {
            int n = Integer.parseInt(mid.substring(1));
            return n >= 2 ? n : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /** 기존 파일 첫 줄과 지금 헤더가 같은지. BOM과 줄바꿈은 무시한다. */
    public static boolean headerMatches(String existingFirstLine, String header) {
        if (existingFirstLine == null || header == null) return false;
        return norm(existingFirstLine).equals(norm(header));
    }

    private static String norm(String s) {
        int a = 0, b = s.length();
        while (a < b && s.charAt(a) == '\uFEFF') a++;
        while (b > a && (s.charAt(b - 1) == '\r' || s.charAt(b - 1) == '\n')) b--;
        return s.substring(a, b);
    }
}
