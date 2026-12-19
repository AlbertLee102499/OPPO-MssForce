package io.xswl.mssforce.hook;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * 智能媒体控制（com.oplus.smartmediacontroller，声音分轨面板）进程。
 * V2.a / d2.g / d2.e 是该应用的混淆类名，随系统版本可能变化。
 */
final class ClientHook {
    private static Method enableMethod;

    private ClientHook() {
    }

    static void install(ClassLoader cl) {
        hookPanelClient(cl);
        ClientSession.enableMethod = enableMethod;
        ClientSession.install(cl);
        hookPrepare(cl);
        hookSpatializerGate(cl);
        hookSupportToast(cl);
    }

    private static boolean isSetMssEnable(Method m) {
        Class<?>[] t = m.getParameterTypes();
        return t.length == 2 && t[0] == String.class
                && (t[1] == Boolean.TYPE || t[1] == Boolean.class)
                && (m.getReturnType() == Integer.TYPE || m.getReturnType() == Integer.class);
    }

    private static boolean isSetTracksGain(Method m) {
        Class<?>[] t = m.getParameterTypes();
        return t.length == 2 && t[0] == String.class && t[1] == float[].class
                && (m.getReturnType() == Integer.TYPE || m.getReturnType() == Integer.class);
    }

    /**
     * 原版在 V2.a 每个首参为 String 的方法上分别挂了"包名换成借用应用""面板查询返回 true"
     * "打开时不自动分离""拖滑条才开启"几个 Hook，靠 ThreadLocal 传原始包名，执行顺序依赖框架。
     * 这里合并成每个方法一个拦截器，顺序固定。
     */
    private static void hookPanelClient(ClassLoader cl) {
        try {
            Class<?> cls = X.findClass("V2.a", cl);
            for (Method m : cls.getDeclaredMethods()) {
                if (enableMethod == null && isSetMssEnable(m)) {
                    enableMethod = m;
                    m.setAccessible(true);
                }
            }
            if (enableMethod == null) {
                L.i("setMssEnable method missing on V2.a");
            }
            int n = 0;
            for (final Method m : cls.getDeclaredMethods()) {
                Class<?>[] t = m.getParameterTypes();
                if (t.length == 0 || t[0] != String.class) {
                    continue;
                }
                final boolean boolQuery = m.getReturnType() == Boolean.TYPE || m.getReturnType() == Boolean.class;
                final boolean setEnable = m.equals(enableMethod);
                final boolean setGain = isSetTracksGain(m);
                X.hook(m, p -> {
                    String orig = (String) p.args[0];
                    boolean forced = ForceList.isForced(orig);
                    if (forced) {
                        p.args[0] = ForceList.DONOR;
                        L.i("donor " + m.getName() + " " + orig + " -> " + ForceList.DONOR);
                    }
                    if (boolQuery && forced) {
                        p.setResult(Boolean.TRUE);
                        L.i("panel query true " + m.getName() + " " + orig);
                        return;
                    }
                    if (p.thisObject != null) {
                        ClientSession.lastInstance = p.thisObject;
                    }
                    if (setEnable && forced && isTrue(p.args[1])) {
                        boolean slider = calledFrom("S0.b", "b");
                        if (io.xswl.mssforce.PkgList.MODE_AUTO.equals(Config.mode())) {
                            // 旧版行为：只拦面板打开时的自动开启
                            if (calledFrom("d2.g", "b")) {
                                p.args[1] = Boolean.FALSE;
                                L.i("skip auto enable on prepare pkg=" + orig);
                            }
                        } else if (slider) {
                            ClientSession.consentFromSlider(orig);
                        } else if (!ClientSession.hasConsent(orig)) {
                            p.args[1] = Boolean.FALSE;
                            L.i("blocked automatic enable for " + orig + " (not chosen by user)");
                        }
                    }
                    if (setGain && forced && calledFrom("S0.b", "b") && enableMethod != null) {
                        ClientSession.consentFromSlider(orig);
                        try {
                            enableMethod.invoke(p.thisObject, p.args[0], Boolean.TRUE);
                            L.i("manual slider enables " + orig);
                        } catch (Throwable th) {
                            L.e("slider enable", th);
                        }
                    }
                }, p -> {
                    if (setEnable) {
                        int r = asInt(p.getResult());
                        L.i("setMssEnable pkg=" + p.args[0] + " enable=" + isTrue(p.args[1]) + " result=" + r
                                + (r == 0 ? " (accepted)" : " (SERVER REJECTED)"));
                    } else if (setGain) {
                        float[] g = (float[]) p.args[1];
                        StringBuilder sb = new StringBuilder();
                        if (g != null) {
                            for (int i = 0; i < g.length; i++) {
                                if (i > 0) {
                                    sb.append(',');
                                }
                                sb.append(g[i]);
                            }
                        }
                        L.i(m.getName() + " tracks pkg=" + p.args[0] + " gain=[" + sb + "] result=" + asInt(p.getResult()));
                    }
                });
                n++;
            }
            L.i("donor rewrite on V2.a x" + n + " as " + ForceList.DONOR);
        } catch (Throwable t) {
            L.e("hookPanelClient", t);
        }
    }

    private static void hookPrepare(ClassLoader cl) {
        try {
            Method prepare = null;
            for (Method m : X.findClass("d2.g", cl).getDeclaredMethods()) {
                if (Modifier.isStatic(m.getModifiers()) && m.getParameterTypes().length == 0 && m.getReturnType() == Boolean.TYPE) {
                    prepare = m;
                    break;
                }
            }
            if (prepare == null) {
                L.i("prepare() missing");
                return;
            }
            X.after(prepare, p -> {
                if (Config.whitelistImpl()) {
                    // 白名单方式走系统原生逻辑，不强行打开面板
                    return;
                }
                L.i("prepare -> " + p.getResult());
                if (Boolean.FALSE.equals(p.getResult())) {
                    p.setResult(Boolean.TRUE);
                    L.i("prepare forced true so the panel stays open");
                }
            });
            L.i("hooked " + prepare);
        } catch (Throwable t) {
            L.e("hookPrepare", t);
        }
    }

    /** 面板检查空间音频冲突时，从 Parcel 读到的状态改成 "false"。 */
    private static void hookSpatializerGate(ClassLoader cl) {
        try {
            Method m = X.findMethod("android.os.Parcel", cl, "readString");
            X.after(m, p -> {
                if (Config.whitelistImpl()) {
                    return; // 白名单方式保留系统对空间音频冲突的判断
                }
                Object r = p.getResult();
                if (!(r instanceof String)) {
                    return;
                }
                String s = (String) r;
                if (s.isEmpty() || "false".equals(s)) {
                    return;
                }
                for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
                    if ("d2.g".equals(e.getClassName()) && "d".equals(e.getMethodName())) {
                        p.setResult("false");
                        L.i("bypass spatializer conflict, was \"" + s + "\"");
                        return;
                    }
                }
            });
        } catch (Throwable t) {
            L.e("hookSpatializerGate", t);
        }
    }

    private static void hookSupportToast(ClassLoader cl) {
        try {
            Method m = X.findMethod("d2.e", cl, "run");
            X.before(m, p -> {
                if (Config.whitelistImpl()) {
                    // 白名单方式下让系统的提示正常弹出，用户能看到被拒绝的原因
                    L.i("panel toast state=" + readOnlyInt(p.thisObject) + " (shown, whitelist impl)");
                    return;
                }
                int state = readOnlyInt(p.thisObject);
                if (state == 1 || state == 3) {
                    L.i("swallow unsupported toast state=" + state);
                    p.setResult(null);
                }
            });
        } catch (Throwable t) {
            L.e("hookSupportToast", t);
        }
    }

    private static int readOnlyInt(Object obj) {
        if (obj == null) {
            return -1;
        }
        try {
            for (Field f : obj.getClass().getDeclaredFields()) {
                if (f.getType() == Integer.TYPE) {
                    f.setAccessible(true);
                    return f.getInt(obj);
                }
            }
        } catch (Throwable ignored) {
        }
        return -1;
    }

    private static boolean isTrue(Object o) {
        return Boolean.TRUE.equals(o);
    }

    private static boolean calledFrom(String cls, String method) {
        for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
            if (cls.equals(e.getClassName()) && method.equals(e.getMethodName())) {
                return true;
            }
        }
        return false;
    }

    private static int asInt(Object o) {
        return o instanceof Number ? ((Number) o).intValue() : -999;
    }
}
