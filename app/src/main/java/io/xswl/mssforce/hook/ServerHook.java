package io.xswl.mssforce.hook;

import android.content.pm.ApplicationInfo;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Enumeration;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import dalvik.system.DexFile;

/** system_server、com.oplus.atlas、音频相关系统进程：让服务端把强开的应用当成借用应用处理。 */
final class ServerHook {
    private static final Set<String> HOOKED = new HashSet<>();

    private ServerHook() {
    }

    static boolean shouldHook(String pkg, String proc) {
        String s = ((pkg == null ? "" : pkg) + " " + (proc == null ? "" : proc)).toLowerCase(Locale.US);
        if (s.contains("smartmediacontroller")) {
            return false;
        }
        return s.contains("atlas") || s.contains("audioeffect") || s.contains("audioserver") || s.contains("dirac")
                || s.contains("multimedia") || s.contains("oplus.audio") || s.contains("coloros.audio") || s.contains("specail");
    }

    /** system_server（新 API 的 onSystemServerStarting，相当于旧版 handleLoadPackage("android")）。 */
    static void installSystemServer(ClassLoader cl) {
        hookAddService(cl);
        hookAudioParameters(cl);
        hookSpProxy(cl);
    }

    static void install(String pkg, String proc, ClassLoader cl, ApplicationInfo appInfo) {
        hookAddService(cl);
        hookAudioParameters(cl);
        hookSpProxy(cl);
        hookWhitelistContains(cl);
        scanMssClasses(pkg, cl, appInfo);
        String p = proc == null ? "" : proc;
        String k = pkg == null ? "" : pkg;
        if (p.contains("persist.multimedia")) {
            EffectHook.watch();
        }
        if (p.contains("atlas") || p.contains("multimedia") || k.contains("atlas")) {
            listenForPackages(cl);
        }
    }

    private static boolean hookedOnce(String key) {
        synchronized (HOOKED) {
            return !HOOKED.add(key);
        }
    }

    private static void hookSpProxy(ClassLoader cl) {
        if (hookedOnce("sp-proxy")) {
            return;
        }
        try {
            Class<?> cls = X.findClass("oplus.spservice.ISpecailizerPLService$Stub$Proxy", cl);
            X.hookAll(cls, "getMssEnable", p -> {
                if (!ForceList.argsContainForced(p.args)) {
                    return;
                }
                if (autoMode()) {
                    // 旧版行为：一律回答已开启
                    p.setResult(Boolean.TRUE);
                    L.i("proxy getMssEnable true " + p.args[0]);
                } else {
                    // 如实回答：查借用应用的真实开关状态
                    rewriteForcedArgs(p.args);
                    L.i("proxy getMssEnable asks donor state for " + p.args[0]);
                }
            }, null);
            X.hookAll(cls, "setMssEnable", p -> {
                if (p.args.length == 0 || !(p.args[0] instanceof String)) {
                    return;
                }
                String s = (String) p.args[0];
                String r = ForceList.rewritePkg(s);
                if (!r.equals(s)) {
                    p.args[0] = r;
                    L.i("proxy setMssEnable " + s + " -> " + r);
                }
            }, null);
            L.i("hook Specailizer proxy");
        } catch (Throwable t) {
            L.i("no Specailizer proxy: " + t.getClass().getSimpleName());
        }
    }

    /** atlas 进程：列表变化后让它把 uid 映射重新推给 audioserver。 */
    private static void listenForPackages(final ClassLoader cl) {
        if (hookedOnce("uidmap-" + System.identityHashCode(cl))) {
            return;
        }
        Thread t = new Thread(new Runnable() {
            private String last = "";

            @Override
            public void run() {
                while (true) {
                    try {
                        Thread.sleep(1000L);
                        Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
                        if (app == null) {
                            continue;
                        }
                        String now = io.xswl.mssforce.PkgList.join(Config.packages());
                        if (!now.equals(last)) {
                            last = now;
                            X.callStatic(X.findClass("com.oplus.atlas.OplusAtlasInterface$ListHelperInterface", cl), "updateUidMapToAudioServer");
                            L.i("repush uidmap " + now.replace('\n', ' '));
                        }
                    } catch (Throwable th) {
                        L.i("repush " + th.getClass().getSimpleName() + " " + th.getMessage());
                        try {
                            Thread.sleep(10000L);
                        } catch (InterruptedException ignored) {
                            return;
                        }
                    }
                }
            }
        }, "mss-uidmap");
        t.setDaemon(true);
        t.start();
    }

    private static void hookAddService(ClassLoader cl) {
        if (hookedOnce("addService")) {
            return;
        }
        try {
            Class<?> sm = X.findClass("android.os.ServiceManager", cl);
            X.hookAll(sm, "addService", p -> noteBinder("addService", p.args), null);
            try {
                Method gs = sm.getDeclaredMethod("getService", String.class);
                gs.setAccessible(true);
                noteBinder("getService", new Object[]{"SpecailizerPLService", gs.invoke(null, "SpecailizerPLService")});
            } catch (Throwable t) {
                L.i("getService SpecailizerPLService: " + t.getClass().getSimpleName() + " " + t.getMessage());
            }
        } catch (Throwable t) {
            L.e("hookAddService", t);
        }
    }

    private static void noteBinder(String how, Object[] args) {
        if (args == null || args.length < 2 || !(args[0] instanceof String)) {
            return;
        }
        String name = (String) args[0];
        String lower = name.toLowerCase(Locale.US);
        if (!lower.contains("specail") && !lower.contains("mss") && !lower.contains("splitter")) {
            return;
        }
        Object binder = args[1];
        String cn = binder == null ? "null" : binder.getClass().getName();
        L.i(how + " " + name + " binder=" + cn);
        if (binder == null) {
            return;
        }
        if (!cn.contains("BinderProxy")) {
            hookMssClass(binder.getClass(), true);
        } else {
            L.i(name + " is in another process. Scope that process (usually com.oplus.atlas) or the effect never attaches.");
        }
    }

    private static void hookAudioParameters(ClassLoader cl) {
        if (hookedOnce("audioParameters")) {
            return;
        }
        try {
            Class<?> as = X.findClass("android.media.AudioSystem", cl);
            X.hookAll(as, "getParameters", null, p -> {
                if (!(p.getResult() instanceof String)) {
                    return;
                }
                String key = (p.args.length > 0 && p.args[0] instanceof String) ? (String) p.args[0] : "";
                String value = (String) p.getResult();
                String lk = key.toLowerCase(Locale.US);
                String lv = value.toLowerCase(Locale.US);
                boolean mssKey = lk.contains("mss") || lk.contains("splitter") || lk.contains("vocal");
                boolean looksLikeList = countOf(value, "com.") >= 3 && containsAnchor(lv);
                if (mssKey || lv.contains("mss") || looksLikeList) {
                    L.i("getParameters key=" + key + " value=" + trim(value));
                    if (mssKey || looksLikeList) {
                        String out = appendForced(value);
                        if (!out.equals(value)) {
                            p.setResult(out);
                            L.i("getParameters appended forced packages");
                        }
                    }
                }
            });
            X.hookAll(as, "setParameters", p -> {
                if (p.args.length == 0 || !(p.args[0] instanceof String)) {
                    return;
                }
                String s = (String) p.args[0];
                String lower = s.toLowerCase(Locale.US);
                boolean uidmap = lower.startsWith("update_uidmap=") || lower.startsWith("add_uidmap=");
                boolean mss = lower.contains("mss") || lower.contains("splitter") || lower.contains("vocal") || lower.contains("specail");
                if (!uidmap && !mss) {
                    return;
                }
                String r = ForceList.rewritePackages(s);
                if (!r.equals(s)) {
                    p.args[0] = r;
                    L.i("uidmap/mss donor " + trim(snippet(s)) + " => " + trim(snippet(r)));
                } else if (mss) {
                    L.i("setParameters " + trim(s));
                }
            }, null);
        } catch (Throwable t) {
            L.e("hookAudioParameters", t);
        }
    }

    /**
     * 白名单通常是 ArrayList/HashSet 里的一串包名，查询强开应用时返回 true。
     * 这是热点路径，直接写拦截器，先做最便宜的判断，不走 X 包装避免每次分配。
     */
    private static void hookWhitelistContains(ClassLoader cl) {
        if (hookedOnce("contains")) {
            return;
        }
        String[] classes = {"java.util.ArrayList", "java.util.HashSet", "java.util.LinkedHashSet", "java.util.concurrent.CopyOnWriteArrayList"};
        for (String cn : classes) {
            try {
                for (Method m : X.findClass(cn, cl).getDeclaredMethods()) {
                    if (!m.getName().equals("contains") || m.getParameterTypes().length != 1) {
                        continue;
                    }
                    ModuleMain.get().hook(m).intercept(chain -> {
                        Object arg = chain.getArg(0);
                        if (arg instanceof String && ForceList.isForced((String) arg)) {
                            Object self = chain.getThisObject();
                            if (self instanceof Collection) {
                                try {
                                    Collection<?> c = (Collection<?>) self;
                                    int size = c.size();
                                    if (size >= 1 && size <= 400 && collectionLooksLikeMssList(c)) {
                                        L.i("whitelist contains(" + arg + ") forced true, listSize=" + size);
                                        return Boolean.TRUE;
                                    }
                                } catch (Throwable t) {
                                    L.e("contains hook", t);
                                }
                            }
                        }
                        return chain.proceed();
                    });
                }
            } catch (Throwable t) {
                L.e("contains " + cn, t);
            }
        }
    }

    private static boolean collectionLooksLikeMssList(Collection<?> c) {
        int i = 0;
        for (Object o : c) {
            if (++i > 48) {
                return false;
            }
            if (o instanceof String && containsAnchor(((String) o).toLowerCase(Locale.US))) {
                return true;
            }
        }
        return false;
    }

    private static void scanMssClasses(String pkg, ClassLoader cl, ApplicationInfo ai) {
        if (ai == null || ai.sourceDir == null || hookedOnce("scan-" + ai.sourceDir)) {
            return;
        }
        DexFile dex = null;
        try {
            dex = new DexFile(ai.sourceDir);
            Enumeration<String> entries = dex.entries();
            List<String> found = new ArrayList<>();
            while (entries.hasMoreElements()) {
                String n = entries.nextElement();
                String l = n.toLowerCase(Locale.US);
                if ((l.contains("specail") || l.contains("mss") || l.contains("splitter") || l.contains("vocaltrack"))
                        && !l.contains("dismiss") && !l.contains("permission")) {
                    found.add(n);
                }
            }
            L.i("mss-like classes in " + pkg + ": " + found.size());
            for (String n : found) {
                L.i("class " + n);
                try {
                    hookMssClass(cl.loadClass(n), false);
                } catch (Throwable t) {
                    L.e("load " + n, t);
                }
            }
        } catch (Throwable t) {
            L.e("scanMssClasses", t);
        } finally {
            if (dex != null) {
                try {
                    dex.close();
                } catch (Throwable ignored) {
                }
            }
        }
    }

    private static void hookMssClass(Class<?> cls, boolean logInts) {
        if (cls == null) {
            return;
        }
        synchronized (HOOKED) {
            if (!HOOKED.add(cls.getName())) {
                return;
            }
        }
        for (int depth = 0; cls != null && cls != Object.class && depth < 4; depth++) {
            for (Method m : cls.getDeclaredMethods()) {
                if (Modifier.isAbstract(m.getModifiers()) || m.getParameterTypes().length == 0 || !hasStringParam(m)) {
                    continue;
                }
                final String id = cls.getName() + "#" + m.getName();
                String lower = m.getName().toLowerCase(Locale.US);
                if (lower.contains("block") || lower.contains("deny") || lower.contains("forbid") || lower.contains("black")) {
                    continue;
                }
                try {
                    if (m.getReturnType() == Boolean.TYPE || m.getReturnType() == Boolean.class) {
                        if (lower.startsWith("get") && !lower.contains("mss")) {
                            L.i("leave query alone " + id);
                        } else {
                            final boolean stateQuery = isStateQuery(lower);
                            X.before(m, p -> {
                                if (!ForceList.argsContainForced(p.args)) {
                                    return;
                                }
                                if (stateQuery && !autoMode()) {
                                    // "开没开"类的查询不再谎报，改成查借用应用的真实状态
                                    rewriteForcedArgs(p.args);
                                    L.i("state query " + id + " -> donor");
                                } else {
                                    p.setResult(Boolean.TRUE);
                                    L.i("force true " + id + " args=" + argBrief(p.args));
                                }
                            });
                            L.i("hook bool " + id);
                        }
                    } else if (logInts && (m.getReturnType() == Integer.TYPE || m.getReturnType() == Integer.class)) {
                        X.after(m, p -> {
                            if (ForceList.argsContainForced(p.args)) {
                                L.i("int " + id + " result=" + p.getResult() + " args=" + argBrief(p.args));
                            }
                        });
                    }
                } catch (Throwable t) {
                    L.e("hook " + id, t);
                }
            }
            cls = cls.getSuperclass();
        }
    }

    private static boolean autoMode() {
        return io.xswl.mssforce.PkgList.MODE_AUTO.equals(Config.mode());
    }

    /** 方法名像是在问"当前是否开启"，而不是"是否支持/允许"。 */
    private static boolean isStateQuery(String lowerName) {
        if (lowerName.contains("support") || lowerName.contains("allow") || lowerName.contains("white")
                || lowerName.contains("permit") || lowerName.contains("avail")) {
            return false;
        }
        return lowerName.contains("enable") || lowerName.contains("open") || lowerName.contains("state")
                || lowerName.contains("status") || lowerName.contains("ison") || lowerName.contains("active");
    }

    private static void rewriteForcedArgs(Object[] args) {
        for (int i = 0; i < args.length; i++) {
            if (args[i] instanceof String && ForceList.isForced((String) args[i])) {
                args[i] = ForceList.DONOR;
            }
        }
    }

    private static boolean hasStringParam(Method m) {
        for (Class<?> c : m.getParameterTypes()) {
            if (c == String.class) {
                return true;
            }
        }
        return false;
    }

    private static boolean containsAnchor(String s) {
        for (String a : ForceList.ANCHORS) {
            if (s.contains(a)) {
                return true;
            }
        }
        return false;
    }

    private static int countOf(String s, String sub) {
        int from = 0;
        int n = 0;
        while (s != null) {
            int i = s.indexOf(sub, from);
            if (i < 0) {
                break;
            }
            n++;
            from = i + sub.length();
        }
        return n;
    }

    private static String appendForced(String s) {
        for (String pkg : ForceList.packages()) {
            if (!s.contains(pkg)) {
                if (s.length() > 0 && !s.endsWith(",") && !s.endsWith(";") && !s.endsWith("|")) {
                    s = s + ",";
                }
                s = s + pkg;
            }
        }
        return s;
    }

    private static String snippet(String s) {
        int i = -1;
        for (String pkg : ForceList.packages()) {
            i = s.indexOf(pkg);
            if (i >= 0) {
                break;
            }
        }
        if (i < 0) {
            i = s.indexOf(ForceList.DONOR);
        }
        if (i < 0) {
            return s;
        }
        return s.substring(Math.max(0, i - 12), Math.min(s.length(), i + 48));
    }

    private static String trim(String s) {
        if (s == null) {
            return "null";
        }
        return s.length() > 240 ? s.substring(0, 240) + "..." : s;
    }

    private static String argBrief(Object[] args) {
        if (args == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (Object o : args) {
            if (sb.length() > 0) {
                sb.append(',');
            }
            if (o instanceof String) {
                sb.append(o);
            } else if (o != null) {
                sb.append(o.getClass().getSimpleName());
            }
        }
        return sb.toString();
    }
}
