package io.xswl.mssforce.hook;

import androidx.annotation.NonNull;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import io.github.libxposed.api.XposedModule;

/**
 * libxposed API 101/102 入口（META-INF/xposed/java_init.list）。
 *
 * 旧版 → 新版对应关系：
 *   initZygote + PlayerHook           → 普通应用进程的 onPackageReady
 *   handleLoadPackage("android")      → onSystemServerStarting（作用域里叫"系统框架"/system）
 *   handleLoadPackage(其它包)          → onPackageReady
 */
public final class ModuleMain extends XposedModule {
    static final String CLIENT = "com.oplus.smartmediacontroller";
    static final String EFFECT = "com.oplus.audio.effectcenter";
    /** 这些进程按系统组件处理，不装 PlayerHook。 */
    private static final Set<String> SYSTEM_TARGETS = new HashSet<>(Arrays.asList(
            "android", "system", CLIENT, EFFECT, "com.oplus.atlas"));

    private static volatile ModuleMain instance;
    private String processName = "";

    public ModuleMain() {
        super();
    }

    static ModuleMain get() {
        ModuleMain m = instance;
        if (m == null) {
            throw new IllegalStateException("module not loaded");
        }
        return m;
    }

    static ModuleMain peek() {
        return instance;
    }

    @Override
    public void onModuleLoaded(@NonNull ModuleLoadedParam param) {
        instance = this;
        processName = param.getProcessName();
    }

    @Override
    public void onSystemServerStarting(@NonNull SystemServerStartingParam param) {
        try {
            L.i("hook server pkg=system proc=" + processName);
            ServerHook.installSystemServer(param.getClassLoader());
            SessionWatcher.start();
            WhitelistInject.install("system_server");
        } catch (Throwable t) {
            L.e("onSystemServerStarting", t);
        }
    }

    /**
     * 实测 onModuleLoaded 给的进程名在 com.oplus.persist.multimedia 这类系统常驻进程里不可靠，
     * 导致这些进程被当成普通应用、没装 ServerHook。这里在包就绪时重新取真实进程名。
     */
    private String realProcessName(PackageReadyParam param) {
        String n = null;
        try {
            n = android.app.Application.getProcessName();
        } catch (Throwable ignored) {
        }
        if (n == null || n.isEmpty()) {
            try {
                Object o = Class.forName("android.app.ActivityThread").getMethod("currentProcessName").invoke(null);
                if (o instanceof String) {
                    n = (String) o;
                }
            } catch (Throwable ignored) {
            }
        }
        if (n == null || n.isEmpty() || n.startsWith("<")) {
            n = processName;
        }
        if ((n == null || n.isEmpty() || n.startsWith("<")) && param.getApplicationInfo().processName != null) {
            n = param.getApplicationInfo().processName;
        }
        return n == null ? "" : n;
    }

    @Override
    public void onPackageReady(@NonNull PackageReadyParam param) {
        String pkg = param.getPackageName();
        ClassLoader cl = param.getClassLoader();
        String loadedName = processName;
        processName = realProcessName(param);
        L.i("package ready pkg=" + pkg + " proc=" + processName + " (loaded as " + loadedName + ") first=" + param.isFirstPackage());
        try {
            if (CLIENT.equals(pkg)) {
                L.i("hook client " + processName);
                WhitelistInject.install(processName);
                ClientHook.install(cl);
                return;
            }
            if (EFFECT.equals(pkg)) {
                L.i("hook effect " + processName);
                WhitelistInject.install(processName);
                EffectHook.install(cl);
                return;
            }
            if (ServerHook.shouldHook(pkg, processName)) {
                L.i("hook server pkg=" + pkg + " proc=" + processName);
                WhitelistInject.install(processName);
                ServerHook.install(pkg, processName, cl, param.getApplicationInfo());
                return;
            }
            if (param.isFirstPackage() && !SYSTEM_TARGETS.contains(pkg)) {
                // 用户勾进作用域的普通应用；是否真的生效看运行时的列表，方便随时增删
                L.i("hook player " + pkg + " proc=" + processName + (ForceList.isForced(pkg) ? "" : " (inactive: not in list or whitelist impl)"));
                PlayerHook.install(pkg);
            }
        } catch (Throwable t) {
            L.e("onPackageReady " + pkg, t);
        }
    }
}
