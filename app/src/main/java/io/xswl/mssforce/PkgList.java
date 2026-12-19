package io.xswl.mssforce;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/** 包名列表的解析与序列化，模块 App 和 Hook 侧共用。不依赖 Android/Xposed 以外的东西。 */
public final class PkgList {
    public static final String MODULE = "io.xswl.mssforce";
    /** 借用的白名单应用：强开的应用对系统一律伪装成它。 */
    public static final String DONOR = "tv.danmaku.bili";
    public static final String DEFAULT = "com.ss.android.ugc.aweme.lite\ncom.ss.android.ugc.aweme\ncom.ss.android.ugc.live";
    /** RemotePreferences 分组与键名。 */
    public static final String GROUP = "mss";
    public static final String KEY = "packages";
    /** 打开强开应用时的行为。 */
    public static final String KEY_MODE = "mode";
    /** 开始播放时先关闭分轨，弹通知询问（默认）。 */
    public static final String MODE_ASK = "ask";
    /** 旧版行为：系统查询一律回答已开启。 */
    public static final String MODE_AUTO = "auto";
    /** 不提示，只有拖动分轨面板的滑条才开启。 */
    public static final String MODE_MANUAL = "manual";

    /** 实现方式。 */
    public static final String KEY_IMPL = "impl";
    /** 伪装成白名单里的哔哩哔哩（1.x 起的做法）。 */
    public static final String IMPL_DONOR = "donor";
    /** 读取 Multimedia_Daemon_List.xml 时把应用写进 mss-whitelist，走系统原生逻辑。 */
    public static final String IMPL_WHITELIST = "whitelist";
    /** 写进白名单时用的 attribute，和手动改文件验证过的值一致。 */
    public static final String WHITELIST_ATTRIBUTE = "3";

    /** 默认（没设置过）用白名单方式；只有明确选过 donor 才用借用方式。 */
    public static String normalizeImpl(String m) {
        return IMPL_DONOR.equals(m) ? IMPL_DONOR : IMPL_WHITELIST;
    }

    /** 系统进程发给智能媒体控制的"强开应用开始播放"广播。 */
    public static final String ACTION_SESSION = "io.xswl.mssforce.SESSION";
    /** 通知按钮回传的选择。 */
    public static final String ACTION_CHOICE = "io.xswl.mssforce.CHOICE";

    public static String normalizeMode(String m) {
        if (MODE_AUTO.equals(m) || MODE_MANUAL.equals(m)) {
            return m;
        }
        return MODE_ASK;
    }

    private PkgList() {
    }

    /** null 表示从未保存过，返回默认列表；空文本返回空列表。 */
    public static List<String> parse(String str) {
        if (str == null) {
            str = DEFAULT;
        }
        // LinkedHashSet.add 不调用 contains，避免在 Hook 进程里触发自己的 contains Hook
        LinkedHashSet<String> set = new LinkedHashSet<>();
        for (String token : str.split("[\\n,;\\s]+")) {
            String t = token.trim();
            if (t.length() == 0 || t.startsWith("#")) {
                continue;
            }
            String lower = t.toLowerCase(Locale.US);
            if ("推特".equals(t) || "twitter".equals(lower) || "x".equals(lower)) {
                set.add("com.x.android");
                set.add("com.twitter.android");
            } else if (isPackageName(t) && !DONOR.equals(t) && !MODULE.equals(t)) {
                set.add(t);
            }
        }
        ArrayList<String> list = new ArrayList<>(set);
        // 长包名优先，rewritePackages 替换时不会被短前缀抢先
        Collections.sort(list, (a, b) -> b.length() - a.length());
        return list;
    }

    public static boolean isPackageName(String s) {
        if (s == null || s.length() < 3 || s.indexOf('.') < 0) {
            return false;
        }
        boolean segStart = true;
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '.') {
                if (segStart) {
                    return false;
                }
                segStart = true;
            } else if (segStart) {
                if (!(letter(ch) || ch == '_')) {
                    return false;
                }
                segStart = false;
            } else if (!(letter(ch) || (ch >= '0' && ch <= '9') || ch == '_')) {
                return false;
            }
        }
        return !segStart;
    }

    private static boolean letter(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
    }

    public static String join(List<String> list) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                sb.append('\n');
            }
            sb.append(list.get(i));
        }
        return sb.toString();
    }
}
