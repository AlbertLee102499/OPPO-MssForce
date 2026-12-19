package io.xswl.mssforce.hook;

import android.content.SharedPreferences;

import java.util.Collections;
import java.util.List;

import io.github.libxposed.api.XposedInterface;
import io.xswl.mssforce.PkgList;

/**
 * Hook 侧读取强开列表。数据来自 LSPosed 的 RemotePreferences（存在 LSPosed 数据库里，
 * 作用域内任何进程都能读，改动会实时回调），取代 1.x 的 ContentProvider / 广播 / New XSharedPreferences。
 */
final class Config {
    private static final List<String> DEFAULT_LIST = Collections.unmodifiableList(PkgList.parse(PkgList.DEFAULT));
    private static final ThreadLocal<Boolean> LOADING = new ThreadLocal<>();

    private static volatile List<String> cache;
    private static volatile String cacheRaw;
    private static volatile boolean unavailable;
    private static volatile String mode = PkgList.MODE_ASK;
    private static volatile String impl = PkgList.IMPL_DONOR;
    private static SharedPreferences prefs;
    private static SharedPreferences.OnSharedPreferenceChangeListener listener;

    private Config() {
    }

    static List<String> packages() {
        List<String> c = cache;
        if (c != null) {
            return c;
        }
        // 第一次读取可能触发 contains 等 Hook，再回到这里，直接给默认值避免递归
        if (LOADING.get() != null) {
            return DEFAULT_LIST;
        }
        LOADING.set(Boolean.TRUE);
        try {
            load();
            c = cache;
            return c != null ? c : DEFAULT_LIST;
        } finally {
            LOADING.remove();
        }
    }

    static boolean isForced(String pkg) {
        if (pkg == null || pkg.length() == 0) {
            return false;
        }
        List<String> list = packages();
        for (int i = 0; i < list.size(); i++) {
            if (list.get(i).equals(pkg)) {
                return true;
            }
        }
        return false;
    }

    private static synchronized void load() {
        if (cache != null) {
            return;
        }
        if (!unavailable && prefs == null) {
            try {
                ModuleMain m = ModuleMain.get();
                if ((m.getFrameworkProperties() & XposedInterface.PROP_CAP_REMOTE) == 0) {
                    unavailable = true;
                    L.i("framework has no remote preferences, using default list");
                } else {
                    prefs = m.getRemotePreferences(PkgList.GROUP);
                    listener = (p, key) -> {
                        if (key == null || PkgList.KEY.equals(key) || PkgList.KEY_MODE.equals(key) || PkgList.KEY_IMPL.equals(key)) {
                            reload();
                        }
                    };
                    prefs.registerOnSharedPreferenceChangeListener(listener);
                }
            } catch (Throwable t) {
                unavailable = true;
                L.e("getRemotePreferences", t);
            }
        }
        reload();
    }

    /** ask / auto / manual，见 PkgList。读不到配置时按 ask 处理。 */
    static String mode() {
        packages();
        return mode;
    }

    /** donor / whitelist，见 PkgList。 */
    static String impl() {
        packages();
        return impl;
    }

    static boolean whitelistImpl() {
        return PkgList.IMPL_WHITELIST.equals(impl());
    }

    private static synchronized void reload() {
        String raw = null;
        if (prefs != null) {
            try {
                String i = PkgList.normalizeImpl(prefs.getString(PkgList.KEY_IMPL, PkgList.IMPL_DONOR));
                if (!i.equals(impl)) {
                    impl = i;
                    L.i("impl -> " + i);
                }
            } catch (Throwable t) {
                L.e("read impl", t);
            }
            try {
                String m = PkgList.normalizeMode(prefs.getString(PkgList.KEY_MODE, PkgList.MODE_ASK));
                if (!m.equals(mode)) {
                    mode = m;
                    L.i("mode -> " + m);
                }
            } catch (Throwable t) {
                L.e("read mode", t);
            }
            try {
                raw = prefs.contains(PkgList.KEY) ? prefs.getString(PkgList.KEY, PkgList.DEFAULT) : PkgList.DEFAULT;
            } catch (Throwable t) {
                L.e("read packages", t);
            }
        }
        if (raw == null) {
            if (cache == null) {
                cache = DEFAULT_LIST;
                cacheRaw = PkgList.DEFAULT;
                L.i("package list (DEFAULT, remote prefs unavailable): " + PkgList.DEFAULT.replace('\n', ' '));
            }
            return;
        }
        if (cache == null || !raw.equals(cacheRaw)) {
            cache = Collections.unmodifiableList(PkgList.parse(raw));
            cacheRaw = raw;
            L.i("package list (remote): " + (raw.length() == 0 ? "(empty)" : raw.replace('\n', ' ')));
        }
    }
}
