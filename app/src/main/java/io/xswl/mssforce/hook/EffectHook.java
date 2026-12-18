package io.xswl.mssforce.hook;

import java.lang.ref.Reference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;

/* loaded from: classes.dex */
final class EffectHook {
    private static volatile long cacheAt;
    private static volatile boolean cacheOn;
    private static volatile boolean installed;
    private static volatile boolean loggedQueryFail;
    private static volatile boolean watched;

    private EffectHook() {
    }

    static void watch() {
        if (watched) {
            scanLoaded();
            return;
        }
        watched = true;
        try {
            X.after(X.findMethod("android.app.LoadedApk", null, "getClassLoader"),
                    p -> consider(p.thisObject, (ClassLoader) p.getResult()));
            L.i("watching LoadedApk for effectcenter");
        } catch (Throwable th) {
            L.e("watch LoadedApk", th);
        }
        scanLoaded();
    }

    private static void scanLoaded() {
        try {
            Class<?> cls = Class.forName("android.app.ActivityThread");
            Object invoke = cls.getMethod("currentActivityThread", new Class[0]).invoke(null, new Object[0]);
            if (invoke == null) {
                return;
            }
            String[] strArr = {"mPackages", "mResourcePackages"};
            for (int i = 0; i < 2; i++) {
                Field declaredField = cls.getDeclaredField(strArr[i]);
                declaredField.setAccessible(true);
                Object obj = declaredField.get(invoke);
                if (obj instanceof Map) {
                    for (Object obj2 : ((Map) obj).values()) {
                        if (obj2 instanceof Reference) {
                            obj2 = ((Reference) obj2).get();
                        }
                        if (obj2 != null) {
                            Object invoke2 = obj2.getClass().getMethod("getClassLoader", new Class[0]).invoke(obj2, new Object[0]);
                            if (invoke2 instanceof ClassLoader) {
                                consider(obj2, (ClassLoader) invoke2);
                            }
                        }
                    }
                }
            }
        } catch (Throwable th) {
            L.e("scanLoaded effect", th);
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static void consider(Object obj, ClassLoader classLoader) {
        if (installed || obj == null || classLoader == null) {
            return;
        }
        try {
            if (!"com.oplus.audio.effectcenter".equals((String) obj.getClass().getMethod("getPackageName", new Class[0]).invoke(obj, new Object[0]))) {
                return;
            }
            install(classLoader);
        } catch (Throwable th) {
            L.e("consider effect", th);
        }
    }

    static void install(ClassLoader classLoader) {
        if (installed) {
            return;
        }
        synchronized (EffectHook.class) {
            if (installed) {
                return;
            }
            int hookScene = hookScene(classLoader);
            boolean hookSetProfile = hookSetProfile(classLoader);
            if (hookScene == 0 && !hookSetProfile) {
                L.i("effect classloader has no d0.f / c0.a");
            } else {
                installed = true;
                L.i("effect hooks scene x" + hookScene + " setProfile=" + hookSetProfile);
            }
        }
    }

    private static int hookScene(final ClassLoader classLoader) {
        try {
            int i = 0;
            for (final Method method : classLoader.loadClass("d0.f").getDeclaredMethods()) {
                if (method.getReturnType() == Integer.TYPE) {
                    Class<?>[] parameterTypes = method.getParameterTypes();
                    if (parameterTypes.length != 0 && List.class.isAssignableFrom(parameterTypes[0])) {
                        X.after(method, p -> {
                            if ((p.args[0] instanceof List) && hasTarget((List<?>) p.args[0]) && mssOn(classLoader)) {
                                int movie = movieProfile(p.thisObject);
                                int old = p.getResult() instanceof Integer ? (Integer) p.getResult() : -1;
                                if (old != movie) {
                                    p.setResult(movie);
                                    L.i("dolby " + method.getName() + " " + old + " -> movie " + movie);
                                }
                            }
                        });
                        i++;
                    }
                }
            }
            return i;
        } catch (Throwable th) {
            L.e("hookScene", th);
            return 0;
        }
    }

    private static boolean hookSetProfile(final ClassLoader classLoader) {
        try {
            boolean z = false;
            for (Method method : classLoader.loadClass("c0.a").getDeclaredMethods()) {
                Class<?>[] parameterTypes = method.getParameterTypes();
                if (method.getReturnType() == Boolean.TYPE && parameterTypes.length == 1 && parameterTypes[0] == Integer.TYPE) {
                    X.before(method, p -> {
                        if (!mssOn(classLoader)) {
                            return;
                        }
                        int v = p.args[0] instanceof Integer ? (Integer) p.args[0] : -1;
                        if (v != 1 && v != 12) {
                            p.args[0] = 1;
                            L.i("dolby setProfile " + v + " -> movie 1");
                        }
                    });
                    z = true;
                }
            }
            return z;
        } catch (Throwable th) {
            L.e("hookSetProfile", th);
            return false;
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static boolean hasTarget(List<?> list) {
        for (Object obj : list) {
            if ((obj instanceof String) && ForceList.isForced((String) obj)) {
                return true;
            }
        }
        return false;
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static boolean mssOn(ClassLoader classLoader) {
        long nanoTime = System.nanoTime();
        if (nanoTime - cacheAt < 500000000) {
            return cacheOn;
        }
        boolean queryMss = queryMss(classLoader);
        cacheOn = queryMss;
        cacheAt = nanoTime;
        return queryMss;
    }

    private static boolean queryMss(ClassLoader classLoader) {
        Object data = null;
        Object reply = null;
        try {
            Class<?> cls = Class.forName("android.os.Parcel", false, classLoader);
            data = cls.getMethod("obtain").invoke(null);
            reply = cls.getMethod("obtain").invoke(null);
            cls.getMethod("writeInterfaceToken", String.class).invoke(data, "oplus.spservice.ISpecailizerPLService");
            cls.getMethod("writeString", String.class).invoke(data, ForceList.DONOR);
            Object binder = Class.forName("android.os.ServiceManager", false, classLoader).getMethod("getService", String.class).invoke(null, "SpecailizerPLService");
            if (binder == null) {
                return false;
            }
            Boolean ok = (Boolean) Class.forName("android.os.IBinder", false, classLoader)
                    .getMethod("transact", Integer.TYPE, cls, cls, Integer.TYPE).invoke(binder, 43, data, reply, 0);
            if (ok == null || !ok) {
                return false;
            }
            cls.getMethod("readException").invoke(reply);
            return ((Integer) cls.getMethod("readInt").invoke(reply)) != 0;
        } catch (Throwable th) {
            if (!loggedQueryFail) {
                loggedQueryFail = true;
                L.e("getMssEnable donor", th);
            }
            return false;
        } finally {
            recycle(data);
            recycle(reply);
        }
    }

    private static void recycle(Object obj) {
        if (obj == null) {
            return;
        }
        try {
            obj.getClass().getMethod("recycle", new Class[0]).invoke(obj, new Object[0]);
        } catch (Throwable th) {
        }
    }

    /* JADX INFO: Access modifiers changed from: private */
    public static int movieProfile(Object obj) {
        boolean z;
        Object field;
        try {
            Object field2 = field(obj, "c");
            z = field2 != null && (bool(field2, "isWiredHeadsetOn") || bool(field2, "isBluetoothA2dpOn"));
            if (!galleryEffect() || z || (field = field(obj, "a")) == null) {
                return 1;
            }
            Object invoke = field.getClass().getMethod("getSystemService", String.class).invoke(field, "window");
            Object invoke2 = invoke.getClass().getMethod("getDefaultDisplay", new Class[0]).invoke(invoke, new Object[0]);
            int intValue = ((Integer) invoke2.getClass().getMethod("getRotation", new Class[0]).invoke(invoke2, new Object[0])).intValue();
            return (intValue == 1 || intValue == 3) ? 1 : 12;
        } catch (Throwable th) {
            L.e("movieProfile", th);
            return 1;
        }
    }

    private static boolean galleryEffect() {
        try {
            return Boolean.TRUE.equals(Class.forName("android.os.SystemProperties").getMethod("getBoolean", String.class, Boolean.TYPE).invoke(null, "ro.oplus.audio.effect.gallery_effect", Boolean.FALSE));
        } catch (Throwable th) {
            return false;
        }
    }

    private static Object field(Object obj, String str) throws Exception {
        for (Class<?> cls = obj.getClass(); cls != null; cls = cls.getSuperclass()) {
            try {
                Field declaredField = cls.getDeclaredField(str);
                declaredField.setAccessible(true);
                return declaredField.get(obj);
            } catch (NoSuchFieldException e) {
            }
        }
        return null;
    }

    private static boolean bool(Object obj, String str) throws Exception {
        return Boolean.TRUE.equals(obj.getClass().getMethod(str, new Class[0]).invoke(obj, new Object[0]));
    }
}
