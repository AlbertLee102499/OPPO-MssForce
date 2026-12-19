package io.xswl.mssforce.hook;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import io.xswl.mssforce.PkgList;

/**
 * "写入系统白名单"方案，运行在 Atlas（com.oplus.atlas，进程 com.oplus.persist.multimedia）里。
 *
 * 依据 atlasService 17.0.1 的实现：
 * - OplusAtlasListHelper 依次加载 system_ext/etc/Multimedia_Daemon_List.xml 和
 *   data/oplus/multimedia/Multimedia_Daemon_Online_List.xml（RUS 线上名单）。
 *   它自己不解析 mss-whitelist（getTagType 返回 NONE），加载线上名单后把文件设为全局可读，
 *   并 setParameters("rom_update=true") 让原生音频服务重新读取名单。
 * - RUS 下发新名单时走 OplusAtlasRomUpdateHelper.saveToFile(xml, 线上名单路径)。
 *
 * 所以这里做两件事：
 * 1. 改写线上名单（没有就以 system_ext 的为底创建），在 &lt;mss-whitelist&gt; 末尾加上强开的应用，
 *    然后 rom_update=true 通知原生服务重读。列表变化时重复一次，删掉的应用会被撤回。
 * 2. 拦截 saveToFile，RUS 下发的新名单写盘前也补上。
 *
 * 加进去的条目包在 mssforce 注释之间，方便下次精确撤回，系统原有条目一个字节都不动。
 */
final class AtlasWhitelist {
    static final String DATA = "/data/oplus/multimedia/Multimedia_Daemon_Online_List.xml";
    static final String SYSTEM = "/system_ext/etc/Multimedia_Daemon_List.xml";
    private static final String OPEN = "<mss-whitelist>";
    private static final String CLOSE = "</mss-whitelist>";
    private static final String BEGIN = "<!-- mssforce:begin -->";
    private static final String BEGIN_CREATED = "<!-- mssforce:begin created -->";
    private static final String END = "<!-- mssforce:end -->";
    /** 插入时固定以 "\n    " 开头，撤回时连同它一起精确去掉，保证和原文件逐字节一致。 */
    private static final String LEAD = "\n    ";
    private static final Pattern REGION = Pattern.compile("\n    <!-- mssforce:begin[^>]*-->.*?<!-- mssforce:end -->", Pattern.DOTALL);

    private static final ScheduledExecutorService EXEC = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "mss-whitelist");
        t.setDaemon(true);
        return t;
    });
    private static ClassLoader cl;
    private static volatile boolean installed;

    private AtlasWhitelist() {
    }

    static void install(ClassLoader classLoader) {
        if (installed) {
            return;
        }
        installed = true;
        cl = classLoader;
        hookRusSave();
        hookHelperCreated();
        Config.addListener(() -> EXEC.schedule(AtlasWhitelist::apply, 500, TimeUnit.MILLISECONDS));
    }

    /** RUS 下发的名单写盘前补上（只在白名单方案下）。 */
    private static void hookRusSave() {
        try {
            Method save = X.findMethod("com.oplus.atlas.OplusAtlasRomUpdateHelper", cl, "saveToFile", String.class, String.class);
            X.before(save, p -> {
                if (!Config.whitelistImpl() || !(p.args[0] instanceof String) || !(p.args[1] instanceof String)) {
                    return;
                }
                if (!((String) p.args[1]).endsWith("Multimedia_Daemon_Online_List.xml")) {
                    return;
                }
                String out = rewrite((String) p.args[0], true, false);
                if (out != null) {
                    p.args[0] = out;
                    L.i("whitelist: patched RUS list before save");
                }
            });
            L.i("whitelist: hooked RUS saveToFile");
        } catch (Throwable t) {
            L.e("whitelist hook saveToFile", t);
        }
    }

    /** ListHelper 构造完（已经加载过名单）后，补一次线上名单。 */
    private static void hookHelperCreated() {
        try {
            Class<?> h = X.findClass("com.oplus.atlas.OplusAtlasListHelper", cl);
            for (Constructor<?> c : h.getDeclaredConstructors()) {
                X.after(c, p -> {
                    EXEC.schedule(AtlasWhitelist::apply, 3, TimeUnit.SECONDS);
                    // 开机早期配置可能还没就绪，稍后再核对一次（幂等）
                    EXEC.schedule(AtlasWhitelist::apply, 30, TimeUnit.SECONDS);
                });
            }
            L.i("whitelist: hooked OplusAtlasListHelper constructor");
        } catch (Throwable t) {
            L.e("whitelist hook helper", t);
        }
    }

    /** 让线上名单和当前设置一致，然后通知原生服务重读、重推 uidmap。 */
    static synchronized void apply() {
        try {
            boolean want = Config.whitelistImpl() && !Config.packages().isEmpty();
            File data = new File(DATA);
            String current = data.exists() ? read(data) : null;
            boolean changedFile = false;
            File sysFile = new File(SYSTEM);
            long sysVersion = sysFile.exists() ? version(read(sysFile)) : -1;
            if (current != null) {
                boolean created = current.contains(BEGIN_CREATED);
                L.i("whitelist: online list v" + version(current) + (created ? " (created by module)" : "")
                        + (current.contains("mssforce:begin") ? " has entries" : " no entries")
                        + ", system v" + sysVersion + ", impl=" + Config.impl());
                String out = rewrite(current, want, created);
                if (want && created) {
                    String bumped = ensureNewerThanSystem(out == null ? current : out, sysVersion);
                    if (!bumped.equals(out == null ? current : out)) {
                        out = bumped;
                    }
                }
                if (out == null) {
                    L.i("whitelist: online list already up to date");
                } else if (!want && created) {
                    // 这份文件是我们从 system_ext 复制出来的，撤回时直接删掉，恢复原样
                    if (data.delete()) {
                        L.i("whitelist: removed online list created by module");
                        changedFile = true;
                    }
                } else {
                    write(data, out);
                    changedFile = true;
                    L.i("whitelist: online list " + (want ? "updated" : "cleaned"));
                }
            } else if (want) {
                File sys = sysFile;
                if (!sys.exists()) {
                    L.i("whitelist: no " + SYSTEM + ", nothing to do");
                    return;
                }
                String out = rewrite(read(sys), true, true);
                if (out != null) {
                    out = ensureNewerThanSystem(out, sysVersion);
                    File dir = data.getParentFile();
                    if (dir != null && !dir.exists() && !dir.mkdirs()) {
                        L.i("whitelist: cannot create " + dir);
                        return;
                    }
                    write(data, out);
                    changedFile = true;
                    L.i("whitelist: created online list from " + SYSTEM);
                }
            }
            if (changedFile) {
                notifyNative();
            }
            repushUidMap();
        } catch (Throwable t) {
            L.e("whitelist apply", t);
        }
    }

    /**
     * 返回改写后的内容；不需要改动时返回 null。
     * want=false 时只撤回之前加的条目。
     */
    static String rewrite(String xml, boolean want, boolean created) {
        String base = stripRegion(xml);
        String out = base;
        if (want) {
            int a = base.indexOf(OPEN);
            int b = a < 0 ? -1 : base.indexOf(CLOSE, a);
            if (a < 0 || b < 0) {
                L.i("whitelist: list has no " + OPEN + " block");
                return xml.equals(base) ? null : base;
            }
            String block = base.substring(a, b);
            List<String> pkgs = Config.packages();
            StringBuilder add = new StringBuilder();
            StringBuilder names = new StringBuilder();
            for (String pkg : pkgs) {
                if (block.contains("<name>" + pkg + "</name>")) {
                    continue; // 系统名单里本来就有
                }
                add.append("        <name>").append(pkg).append("</name>\n")
                        .append("        <attribute>").append(PkgList.WHITELIST_ATTRIBUTE).append("</attribute>\n");
                names.append(' ').append(pkg);
            }
            if (add.length() > 0) {
                String region = LEAD + (created ? BEGIN_CREATED : BEGIN) + "\n" + add + "    " + END;
                // 多行文件插在 </mss-whitelist> 上一行的行尾，缩进整齐；单行内容直接插在标签前
                int lineStart = base.lastIndexOf('\n', b);
                boolean ownLine = lineStart >= a && base.substring(lineStart + 1, b).trim().isEmpty();
                int at = ownLine ? lineStart : b;
                out = base.substring(0, at) + region + base.substring(at);
                L.i("whitelist: entries" + names);
            }
        }
        return out.equals(xml) ? null : out;
    }

    private static final Pattern VERSION = Pattern.compile("<version>\\s*(\\d+)\\s*</version>");

    static long version(String xml) {
        if (xml == null) {
            return -1;
        }
        Matcher m = VERSION.matcher(xml);
        return m.find() ? Long.parseLong(m.group(1)) : -1;
    }

    /**
     * 模块创建的线上名单，版本号要比 system_ext 的大：原生服务开机时很可能只在线上名单更新时才用它，
     * 版本打平就退回系统自带名单，加进去的应用就丢了。只改模块自己创建的文件，撤回时整份删除。
     */
    static String ensureNewerThanSystem(String xml, long sysVersion) {
        long v = version(xml);
        if (sysVersion < 0 || v < 0 || v > sysVersion) {
            return xml;
        }
        Matcher m = VERSION.matcher(xml);
        if (!m.find()) {
            return xml;
        }
        String out = xml.substring(0, m.start(1)) + (sysVersion + 1) + xml.substring(m.end(1));
        L.i("whitelist: online list version " + v + " -> " + (sysVersion + 1) + " (system " + sysVersion + ")");
        return out;
    }

    static String stripRegion(String xml) {
        Matcher m = REGION.matcher(xml);
        return m.find() ? m.replaceAll("") : xml;
    }

    private static String read(File f) throws Exception {
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static void write(File f, String s) throws Exception {
        try (FileOutputStream out = new FileOutputStream(f)) {
            out.write(s.getBytes(StandardCharsets.UTF_8));
            out.getFD().sync();
        }
        // 和 Atlas 的 changeFilePermisson 一样，让原生服务能读
        f.setReadable(true, false);
    }

    /** 和 Atlas 加载线上名单后做的一样：发名单更新事件，rom_update=true 让原生服务重读。 */
    private static void notifyNative() {
        try {
            Class<?> ed = X.findClass("com.oplus.atlas.OplusAtlasInterface$EventDispatchInterface", cl);
            ed.getMethod("setEvent", String.class, String.class).invoke(null, "atlas_event_audio_mmlist_update", "");
        } catch (Throwable t) {
            L.i("whitelist: setEvent failed " + t.getClass().getSimpleName());
        }
        try {
            Object helper = listHelper();
            Object am = helper == null ? null : field(helper.getClass(), "mAudioManager").get(helper);
            if (am instanceof android.media.AudioManager) {
                ((android.media.AudioManager) am).setParameters("rom_update=true");
                L.i("whitelist: rom_update=true sent");
            } else {
                L.i("whitelist: no AudioManager yet, native reload skipped");
            }
        } catch (Throwable t) {
            L.e("whitelist rom_update", t);
        }
    }

    /** 切换方案后 uidmap 里可能还有伪装成哔哩哔哩的条目，让 Atlas 按真实包名重推一遍。 */
    static void repushUidMap() {
        try {
            Object helper = listHelper();
            if (helper == null) {
                return;
            }
            Method m = helper.getClass().getDeclaredMethod("updateUidMapToAudioServer");
            m.setAccessible(true);
            m.invoke(helper);
            L.i("whitelist: uidmap repushed");
        } catch (Throwable t) {
            L.e("whitelist repush uidmap", t);
        }
    }

    static Object listHelper() throws Exception {
        Class<?> ai = X.findClass("com.oplus.atlas.OplusAtlasInterface", cl);
        return field(ai, "mListHelper").get(null);
    }

    private static Field field(Class<?> c, String name) throws NoSuchFieldException {
        for (Class<?> k = c; k != null; k = k.getSuperclass()) {
            try {
                Field f = k.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
            }
        }
        throw new NoSuchFieldException(name);
    }
}
