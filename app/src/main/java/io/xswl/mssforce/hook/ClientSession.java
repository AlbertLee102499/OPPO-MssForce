package io.xswl.mssforce.hook;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.PackageManager;
import android.graphics.drawable.Icon;
import android.os.IBinder;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import io.xswl.mssforce.PkgList;

/**
 * 智能媒体控制进程里的"每次打开都问一下"逻辑。
 *
 * 所有强开的应用对系统来说都是同一个借用应用，分轨开关状态是共用的：在任何一个里开过，
 * 下次打开别的强开应用时也是开着的。所以每个强开应用的新进程第一次播放时，先把分轨关掉，
 * 再用通知询问；只有用户点"开启"或者手动拖滑条才会打开。
 */
final class ClientSession {
    private static final String CHANNEL = "mssforce_prompt";
    private static final String TAG = "mssforce";

    /** 每个包当前（最新）一次会话的 pid。 */
    private static final Map<String, Integer> current = new HashMap<>();
    /** 用户同意开启的会话 pid；-1 表示在没有会话信息时同意的。 */
    private static final Map<String, Integer> consented = new HashMap<>();
    /** 通知按钮的随机校验码，防止别的应用伪造"开启"。 */
    private static final Map<String, Long> tokens = new HashMap<>();
    private static final SecureRandom RNG = new SecureRandom();
    private static final ExecutorService IO = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "mss-client");
        t.setDaemon(true);
        return t;
    });

    private static ClassLoader cl;
    private static volatile Context ctx;
    static volatile Method enableMethod;
    static volatile Object lastInstance;

    private ClientSession() {
    }

    static void install(ClassLoader classLoader) {
        cl = classLoader;
        Thread t = new Thread(ClientSession::waitAndRegister, "mss-client-reg");
        t.setDaemon(true);
        t.start();
    }

    static synchronized boolean hasConsent(String pkg) {
        Integer c = consented.get(pkg);
        if (c == null) {
            return false;
        }
        Integer cur = current.get(pkg);
        return cur == null || c.equals(cur);
    }

    /** 用户在分轨面板里拖了滑条，算作同意本次会话开启。 */
    static void consentFromSlider(String pkg) {
        synchronized (ClientSession.class) {
            Integer cur = current.get(pkg);
            consented.put(pkg, cur == null ? -1 : cur);
        }
        cancel(pkg);
    }

    private static void waitAndRegister() {
        try {
            for (int i = 0; i < 240 && ctx == null; i++) {
                Object app = Class.forName("android.app.ActivityThread").getMethod("currentApplication").invoke(null);
                if (app instanceof Context) {
                    ctx = (Context) app;
                    break;
                }
                Thread.sleep(500L);
            }
            if (ctx == null) {
                L.i("client session: no application context");
                return;
            }
            IntentFilter f = new IntentFilter();
            f.addAction(PkgList.ACTION_SESSION);
            f.addAction(PkgList.ACTION_CHOICE);
            ctx.registerReceiver(new BroadcastReceiver() {
                @Override
                public void onReceive(Context c, Intent intent) {
                    final Intent in = intent;
                    IO.execute(() -> {
                        try {
                            handle(in);
                        } catch (Throwable th) {
                            L.e("client session handle", th);
                        }
                    });
                }
            }, f, Context.RECEIVER_EXPORTED);
            L.i("client session receiver registered");
        } catch (Throwable th) {
            L.e("client session register", th);
        }
    }

    private static void handle(Intent in) {
        String pkg = in.getStringExtra("pkg");
        int pid = in.getIntExtra("pid", -1);
        if (pkg == null || !ForceList.isForced(pkg)) {
            return;
        }
        if (PkgList.ACTION_SESSION.equals(in.getAction())) {
            boolean ask = in.getBooleanExtra("ask", true);
            synchronized (ClientSession.class) {
                current.put(pkg, pid);
            }
            if (hasConsent(pkg)) {
                return;
            }
            L.i("session " + pkg + " pid=" + pid + ": turn separation off" + (ask ? ", ask user" : ""));
            setMss(false);
            if (ask && !PkgList.MODE_MANUAL.equals(Config.mode())) {
                prompt(pkg, pid);
            }
        } else if (PkgList.ACTION_CHOICE.equals(in.getAction())) {
            long token = in.getLongExtra("token", 0L);
            Long want;
            synchronized (ClientSession.class) {
                want = tokens.get(pkg);
            }
            if (want == null || want != token) {
                L.i("ignore choice with bad token for " + pkg);
                return;
            }
            boolean on = in.getBooleanExtra("on", false);
            cancel(pkg);
            if (on) {
                synchronized (ClientSession.class) {
                    consented.put(pkg, pid);
                    tokens.remove(pkg);
                }
                L.i("user enabled separation for " + pkg + " pid=" + pid);
                setMss(true);
            } else {
                synchronized (ClientSession.class) {
                    tokens.remove(pkg);
                }
                L.i("user declined separation for " + pkg + " pid=" + pid);
            }
        }
    }

    private static void prompt(String pkg, int pid) {
        Context c = ctx;
        if (c == null) {
            return;
        }
        try {
            NotificationManager nm = c.getSystemService(NotificationManager.class);
            if (!nm.areNotificationsEnabled()) {
                L.i("prompt skipped: notifications are disabled for " + ModuleMain.CLIENT
                        + "; allow them in Settings > Apps, or drag the slider to enable");
                return;
            }
            if (nm.getNotificationChannel(CHANNEL) == null) {
                NotificationChannel ch = new NotificationChannel(CHANNEL, "声音分轨询问（声音分轨强开）", NotificationManager.IMPORTANCE_HIGH);
                ch.setDescription("打开强开的应用时，询问是否开启声音分轨");
                ch.setSound(null, null);
                nm.createNotificationChannel(ch);
            }
            long token = RNG.nextLong();
            synchronized (ClientSession.class) {
                tokens.put(pkg, token);
            }
            String label = label(c, pkg);
            Notification n = new Notification.Builder(c, CHANNEL)
                    .setSmallIcon(Icon.createWithResource("android", android.R.drawable.ic_lock_silent_mode_off))
                    .setContentTitle(label + " 可以使用声音分轨")
                    .setContentText("要把人声和伴奏分开调节吗？之后也可以在分轨面板拖动滑条开启。")
                    .setStyle(new Notification.BigTextStyle().bigText("要把人声和伴奏分开调节吗？之后也可以在分轨面板拖动滑条开启。"))
                    .addAction(new Notification.Action.Builder(null, "开启分轨", choice(c, pkg, pid, token, true)).build())
                    .addAction(new Notification.Action.Builder(null, "这次不用", choice(c, pkg, pid, token, false)).build())
                    .setCategory(Notification.CATEGORY_RECOMMENDATION)
                    .setAutoCancel(true)
                    .setOnlyAlertOnce(true)
                    .setTimeoutAfter(30_000L)
                    .build();
            nm.notify(TAG, pkg.hashCode(), n);
            L.i("prompt posted for " + pkg);
        } catch (Throwable th) {
            L.e("prompt " + pkg, th);
        }
    }

    private static PendingIntent choice(Context c, String pkg, int pid, long token, boolean on) {
        Intent i = new Intent(PkgList.ACTION_CHOICE)
                .setPackage(ModuleMain.CLIENT)
                .putExtra("pkg", pkg)
                .putExtra("pid", pid)
                .putExtra("token", token)
                .putExtra("on", on);
        int req = pkg.hashCode() * 2 + (on ? 1 : 0);
        return PendingIntent.getBroadcast(c, req, i, PendingIntent.FLAG_IMMUTABLE | PendingIntent.FLAG_UPDATE_CURRENT);
    }

    private static void cancel(String pkg) {
        Context c = ctx;
        if (c == null) {
            return;
        }
        try {
            c.getSystemService(NotificationManager.class).cancel(TAG, pkg.hashCode());
        } catch (Throwable ignored) {
        }
    }

    private static String label(Context c, String pkg) {
        try {
            PackageManager pm = c.getPackageManager();
            return pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString();
        } catch (Throwable t) {
            return pkg;
        }
    }

    /** 打开/关闭借用应用的分轨。优先直接调系统服务，失败再走面板自己的 V2.a。 */
    static void setMss(boolean on) {
        try {
            Class<?> stub = Class.forName("oplus.spservice.ISpecailizerPLService$Stub", false, cl);
            Object binder = Class.forName("android.os.ServiceManager").getMethod("getService", String.class)
                    .invoke(null, "SpecailizerPLService");
            if (binder != null) {
                Object svc = stub.getMethod("asInterface", IBinder.class).invoke(null, binder);
                for (Method m : svc.getClass().getMethods()) {
                    Class<?>[] t = m.getParameterTypes();
                    if (m.getName().equals("setMssEnable") && t.length == 2 && t[0] == String.class
                            && (t[1] == Boolean.TYPE || t[1] == Boolean.class)) {
                        Object r = m.invoke(svc, ForceList.DONOR, on);
                        L.i("service setMssEnable(" + ForceList.DONOR + ", " + on + ") -> " + r);
                        return;
                    }
                }
            }
        } catch (Throwable th) {
            L.i("service setMssEnable unavailable: " + th.getClass().getSimpleName() + " " + th.getMessage());
        }
        Method m = enableMethod;
        if (m == null) {
            L.i("cannot set separation: no setMssEnable method");
            return;
        }
        try {
            Object inst = null;
            if (!Modifier.isStatic(m.getModifiers())) {
                inst = lastInstance;
                if (inst == null) {
                    inst = singleton(m.getDeclaringClass());
                }
                if (inst == null) {
                    L.i("cannot set separation: no V2.a instance yet");
                    return;
                }
            }
            Object r = m.invoke(inst, ForceList.DONOR, on);
            L.i("V2.a setMssEnable(" + ForceList.DONOR + ", " + on + ") -> " + r);
        } catch (Throwable th) {
            L.e("V2.a setMssEnable", th);
        }
    }

    private static Object singleton(Class<?> cls) {
        try {
            for (Field f : cls.getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) && f.getType() == cls) {
                    f.setAccessible(true);
                    Object o = f.get(null);
                    if (o != null) {
                        return o;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }
}
