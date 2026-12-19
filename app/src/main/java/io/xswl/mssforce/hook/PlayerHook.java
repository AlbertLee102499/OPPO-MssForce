package io.xswl.mssforce.hook;

import java.lang.reflect.Method;

/**
 * 在被强开的应用进程里，让音频走混音器（关 offload / direct / 低延迟），分轨音效才挂得上。
 * 只在作用域内的普通应用进程安装，运行时再按当前包名是否在列表里决定是否生效。
 */
final class PlayerHook {
    private static volatile boolean installed;
    private static volatile String self;

    private PlayerHook() {
    }

    static void install(String packageName) {
        if (installed) {
            return;
        }
        installed = true;
        self = packageName;
        denyDirect("android.media.AudioTrack", "isDirectPlaybackSupported");
        denyDirect("android.media.AudioManager", "isOffloadedPlaybackSupported");
        zeroInt("android.media.AudioSystem", "getDirectPlaybackSupport");
        zeroInt("android.media.AudioSystem", "getOffloadSupport");
        forceBuilder("setOffloadedPlayback", Boolean.FALSE);
        forceBuilder("setPerformanceMode", 0);
        stripAttributeFlags();
    }

    private static boolean forThisApp() {
        String s = self;
        if (s == null && (s = currentPackage()) != null) {
            self = s;
        }
        return s != null && ForceList.isForced(s);
    }

    private static String currentPackage() {
        try {
            Class<?> cls = Class.forName("android.app.ActivityThread");
            Object pkg = cls.getMethod("currentPackageName").invoke(null);
            if (pkg instanceof String && ((String) pkg).length() > 0) {
                return (String) pkg;
            }
            Object proc = cls.getMethod("currentProcessName").invoke(null);
            if (proc instanceof String && ((String) proc).length() > 0) {
                String s = (String) proc;
                int i = s.indexOf(':');
                return i > 0 ? s.substring(0, i) : s;
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static void denyDirect(String cls, String name) {
        try {
            int n = X.hookAll(X.findClass(cls, null), name, p -> {
                if (forThisApp()) {
                    p.setResult(Boolean.FALSE);
                }
            }, null);
            if (n > 0) {
                L.i("player deny " + cls + "#" + name + " x" + n);
            }
        } catch (Throwable t) {
            L.e("deny " + name, t);
        }
    }

    private static void zeroInt(String cls, String name) {
        try {
            int n = X.hookAll(X.findClass(cls, null), name, p -> {
                if (forThisApp()) {
                    p.setResult(0);
                }
            }, null);
            if (n > 0) {
                L.i("player zero " + cls + "#" + name + " x" + n);
            }
        } catch (Throwable t) {
            L.e("zero " + name, t);
        }
    }

    private static void forceBuilder(String name, Object value) {
        try {
            Class<?> type = value instanceof Boolean ? Boolean.TYPE : Integer.TYPE;
            Method m = X.findMethod("android.media.AudioTrack$Builder", null, name, type);
            X.before(m, p -> {
                if (!forThisApp() || p.args.length == 0 || value.equals(p.args[0])) {
                    return;
                }
                L.i("AudioTrack.Builder." + name + " " + p.args[0] + " -> " + value);
                p.args[0] = value;
            });
            L.i("player hook builder " + name);
        } catch (Throwable t) {
            L.i("builder " + name + " not found: " + t.getClass().getSimpleName());
        }
    }

    /**
     * 原版对 setFlags 装了两个 Hook：一个去掉 FLAG_DEEP_BUFFER|FLAG_HW_AV_SYNC 之外的 0x300（~0x300 = -769），
     * 一个去掉 FLAG_LOW_LATENCY（0x100）。0x100 已包含在 0x300 里，合并成一个。
     */
    private static void stripAttributeFlags() {
        try {
            Method m = X.findMethod("android.media.AudioAttributes$Builder", null, "setFlags", Integer.TYPE);
            X.before(m, p -> {
                if (!forThisApp()) {
                    return;
                }
                int v = (Integer) p.args[0];
                int nv = v & ~0x300;
                if (nv != v) {
                    p.args[0] = nv;
                    L.i("AudioAttributes flags " + v + " -> " + nv);
                }
            });
            L.i("player hook AudioAttributes.Builder.setFlags");
        } catch (Throwable t) {
            L.i("setFlags not found: " + t.getClass().getSimpleName());
        }
    }
}
