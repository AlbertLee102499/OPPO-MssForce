package io.xswl.mssforce.hook;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.UserHandle;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import io.xswl.mssforce.PkgList;

/**
 * system_server 里监听播放状态：强开的应用在一个新进程里第一次开始播放时，
 * 通知智能媒体控制先关掉分轨，并按模式弹出询问。
 *
 * 用公开的 AudioPlaybackCallback，比 Hook AudioService 内部方法稳。
 * system_server 有权限拿到真实 uid/pid。
 */
final class SessionWatcher {
    private static final int PLAYER_STATE_STARTED = 2;
    private static final Map<String, Integer> lastPid = new HashMap<>();
    private static volatile boolean started;
    private static Context ctx;

    private SessionWatcher() {
    }

    static void start() {
        if (started) {
            return;
        }
        started = true;
        Thread t = new Thread(SessionWatcher::waitAndRegister, "mss-session");
        t.setDaemon(true);
        t.start();
    }

    private static void waitAndRegister() {
        try {
            Method get = Class.forName("android.os.SystemProperties").getMethod("get", String.class, String.class);
            for (int i = 0; i < 600 && !"1".equals(get.invoke(null, "sys.boot_completed", "0")); i++) {
                Thread.sleep(2000L);
            }
            Thread.sleep(3000L);
            Object at = Class.forName("android.app.ActivityThread").getMethod("currentActivityThread").invoke(null);
            ctx = (Context) at.getClass().getMethod("getSystemContext").invoke(at);
            AudioManager am = ctx.getSystemService(AudioManager.class);
            HandlerThread ht = new HandlerThread("mss-playback");
            ht.start();
            am.registerAudioPlaybackCallback(new AudioManager.AudioPlaybackCallback() {
                @Override
                public void onPlaybackConfigChanged(List<AudioPlaybackConfiguration> configs) {
                    try {
                        onChanged(configs);
                    } catch (Throwable th) {
                        L.e("session onChanged", th);
                    }
                }
            }, new Handler(ht.getLooper()));
            L.i("session watcher registered, mode=" + Config.mode());
        } catch (Throwable th) {
            L.e("session watcher", th);
        }
    }

    private static void onChanged(List<AudioPlaybackConfiguration> configs) throws Exception {
        String mode = Config.mode();
        if (PkgList.MODE_AUTO.equals(mode) || configs == null) {
            return;
        }
        PackageManager pm = ctx.getPackageManager();
        for (AudioPlaybackConfiguration c : configs) {
            int state = intCall(c, "getPlayerState");
            if (state != PLAYER_STATE_STARTED) {
                continue;
            }
            int uid = intCall(c, "getClientUid");
            int pid = intCall(c, "getClientPid");
            if (uid < 10000 || pid <= 0) {
                continue;
            }
            String[] pkgs = pm.getPackagesForUid(uid);
            if (pkgs == null) {
                continue;
            }
            for (String pkg : pkgs) {
                if (!ForceList.isForced(pkg)) {
                    continue;
                }
                Integer prev;
                synchronized (lastPid) {
                    prev = lastPid.put(pkg, pid);
                }
                if (prev != null && prev == pid) {
                    continue;
                }
                L.i("session start pkg=" + pkg + " pid=" + pid + " mode=" + mode);
                Intent i = new Intent(PkgList.ACTION_SESSION)
                        .setPackage(ModuleMain.CLIENT)
                        .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                        .putExtra("pkg", pkg)
                        .putExtra("pid", pid)
                        .putExtra("ask", PkgList.MODE_ASK.equals(mode));
                ctx.sendBroadcastAsUser(i, UserHandle.getUserHandleForUid(uid));
            }
        }
    }

    private static int intCall(Object o, String name) {
        try {
            Method m = o.getClass().getMethod(name);
            Object r = m.invoke(o);
            return r instanceof Integer ? (Integer) r : -1;
        } catch (Throwable t) {
            return -1;
        }
    }
}
