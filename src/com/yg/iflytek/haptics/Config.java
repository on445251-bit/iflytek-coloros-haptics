package com.yg.iflytek.haptics;

public final class Config {
    public static final String PKG = "com.yg.iflytek.haptics";
    public static final String IFLYTEK = "com.iflytek.inputmethod";
    public static final String ACTION_QUERY = "com.yg.iflytek.haptics.QUERY";
    public static final String ACTION_STATE = "com.yg.iflytek.haptics.STATE";
    public static final String EXTRA_ACTIVE = "active";
    public static final String EXTRA_FROM = "from";
    public static final String EXTRA_LOG = "log";
    public static final String TEST_REASON = "IflytekColorOSHapticsTest";
    public static boolean isIflytek(String pkg) {
        return pkg != null && (pkg.equals(IFLYTEK) || pkg.startsWith(IFLYTEK + "."));
    }
}
