package io.xswl.mssforce.hook;

import java.util.List;

/* loaded from: classes.dex */
final class ForceList {
    static final String DONOR = io.xswl.mssforce.PkgList.DONOR;
    static final String[] ANCHORS = {"com.tencent.qqmusic", "com.netease.cloudmusic", "com.kugou.android", "com.heytap.music", "com.luna.music", DONOR};

    private ForceList() {
    }

    /**
     * 借用哔哩哔哩方案里"这个包要不要伪装"。白名单方案下系统已经原生认这些应用，
     * 所有伪装相关的 Hook 都通过这里变成空操作。
     */
    static boolean isForced(String str) {
        return !Config.whitelistImpl() && Config.isForced(str);
    }

    static String rewritePkg(String str) {
        return isForced(str) ? DONOR : str;
    }

    static String rewritePackages(String str) {
        if (str == null) {
            return null;
        }
        for (String str2 : packages()) {
            str = replaceToken(str, ":" + str2, ":tv.danmaku.bili");
            if (str.equals(str2)) {
                str = DONOR;
            }
        }
        return str;
    }

    private static String replaceToken(String str, String str2, String str3) {
        StringBuilder sb = new StringBuilder();
        int i = 0;
        while (true) {
            if (i >= str.length()) {
                break;
            }
            int indexOf = str.indexOf(str2, i);
            if (indexOf < 0) {
                sb.append((CharSequence) str, i, str.length());
                break;
            }
            int length = str2.length() + indexOf;
            char charAt = length < str.length() ? str.charAt(length) : '|';
            if (charAt == '|' || charAt == ',' || charAt == ';' || charAt == ' ' || charAt == '\n') {
                sb.append((CharSequence) str, i, indexOf);
                sb.append(str3);
            } else {
                sb.append((CharSequence) str, i, length);
            }
            i = length;
        }
        return sb.toString();
    }

    static boolean argsContainForced(Object[] objArr) {
        if (objArr == null) {
            return false;
        }
        for (Object obj : objArr) {
            if ((obj instanceof String) && isForced((String) obj)) {
                return true;
            }
        }
        return false;
    }

    static List<String> packages() {
        return Config.whitelistImpl() ? java.util.Collections.<String>emptyList() : Config.packages();
    }
}
