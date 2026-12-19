package io.xswl.mssforce.hook;

import java.io.BufferedInputStream;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.Reader;
import java.io.StringReader;
import java.lang.reflect.Method;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;

import io.xswl.mssforce.PkgList;

/**
 * "写入系统白名单"方案：系统组件解析 Multimedia_Daemon_List.xml（RUS 下发的多媒体名单）时，
 * 在 &lt;mss-whitelist&gt; 里补上强开的应用：
 *
 *     &lt;name&gt;包名&lt;/name&gt;
 *     &lt;attribute&gt;3&lt;/attribute&gt;
 *
 * 和手动修改 /system/system_ext/etc/Multimedia_Daemon_List.xml 效果相同，但不改系统文件。
 * 不依赖解析代码的类名：拦截平台 XML 解析器的输入（XmlPullParser / DOM 用的 KXmlParser，
 * SAX 用的 ExpatReader），只看文档开头是不是这份名单，其它 XML 原样放行。
 */
final class WhitelistInject {
    private static final String MARK = "Multimedia_Daemon_List";
    private static final String OPEN = "<mss-whitelist>";
    private static final String CLOSE = "</mss-whitelist>";
    private static final int PEEK = 2048;
    private static final int MAX = 4 * 1024 * 1024;
    private static volatile boolean installed;

    private WhitelistInject() {
    }

    static void install(String where) {
        if (installed) {
            return;
        }
        installed = true;
        hookKxml(where);
        hookExpat(where);
    }

    private static void hookKxml(String where) {
        try {
            Class<?> k = X.findClass("com.android.org.kxml2.io.KXmlParser", null);
            Method byStream = k.getDeclaredMethod("setInput", InputStream.class, String.class);
            X.before(byStream, p -> {
                if (!Config.whitelistImpl() || !(p.args[0] instanceof InputStream)) {
                    return;
                }
                Object r = maybePatch((InputStream) p.args[0], (String) p.args[1], where);
                if (r != null) {
                    p.args[0] = r;
                }
            });
            Method byReader = k.getDeclaredMethod("setInput", Reader.class);
            X.before(byReader, p -> {
                if (!Config.whitelistImpl() || !(p.args[0] instanceof Reader)) {
                    return;
                }
                Reader r = maybePatch((Reader) p.args[0], where);
                if (r != null) {
                    p.args[0] = r;
                }
            });
            L.i("whitelist inject: KXmlParser hooked in " + where);
        } catch (Throwable t) {
            L.e("whitelist inject KXmlParser", t);
        }
    }

    private static void hookExpat(String where) {
        try {
            Class<?> e = X.findClass("org.apache.harmony.xml.ExpatReader", null);
            Class<?> src = X.findClass("org.xml.sax.InputSource", null);
            Method parse = e.getDeclaredMethod("parse", src);
            X.before(parse, p -> {
                if (!Config.whitelistImpl() || p.args[0] == null) {
                    return;
                }
                org.xml.sax.InputSource is = (org.xml.sax.InputSource) p.args[0];
                if (is.getCharacterStream() != null) {
                    Reader r = maybePatch(is.getCharacterStream(), where);
                    if (r != null) {
                        is.setCharacterStream(r);
                    }
                } else if (is.getByteStream() != null) {
                    InputStream r = maybePatch(is.getByteStream(), is.getEncoding(), where);
                    if (r != null) {
                        is.setByteStream(r);
                    }
                }
            });
            L.i("whitelist inject: ExpatReader hooked in " + where);
        } catch (Throwable t) {
            L.i("whitelist inject: no ExpatReader (" + t.getClass().getSimpleName() + ")");
        }
    }

    /**
     * 返回要交给解析器的新流；返回 null 表示不用换。
     * 先窥探开头，不是这份名单就把缓冲后的流原样交回（已经读过的字节都在缓冲里）。
     */
    private static InputStream maybePatch(InputStream in, String enc, String where) throws Exception {
        BufferedInputStream b = in instanceof BufferedInputStream ? (BufferedInputStream) in : new BufferedInputStream(in, 8192);
        if (!b.markSupported()) {
            return null;
        }
        b.mark(PEEK + 16);
        byte[] head = new byte[PEEK];
        int n = 0;
        while (n < PEEK) {
            int r = b.read(head, n, PEEK - n);
            if (r < 0) {
                break;
            }
            n += r;
        }
        b.reset();
        if (!new String(head, 0, n, StandardCharsets.ISO_8859_1).contains(MARK)) {
            return b == in ? null : b;
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream(256 * 1024);
        byte[] buf = new byte[16384];
        int total = 0;
        for (int r; (r = b.read(buf)) > 0; ) {
            out.write(buf, 0, r);
            total += r;
            if (total > MAX) {
                L.i("whitelist inject: " + MARK + " too large, leave it");
                return new ByteArrayInputStream(out.toByteArray());
            }
        }
        Charset cs = StandardCharsets.UTF_8;
        try {
            if (enc != null) {
                cs = Charset.forName(enc);
            }
        } catch (Throwable ignored) {
        }
        String xml = new String(out.toByteArray(), cs);
        return new ByteArrayInputStream(patch(xml, where).getBytes(cs));
    }

    private static Reader maybePatch(Reader in, String where) throws Exception {
        BufferedReader b = in instanceof BufferedReader ? (BufferedReader) in : new BufferedReader(in, 8192);
        b.mark(PEEK + 16);
        char[] head = new char[PEEK];
        int n = 0;
        while (n < PEEK) {
            int r = b.read(head, n, PEEK - n);
            if (r < 0) {
                break;
            }
            n += r;
        }
        b.reset();
        if (!new String(head, 0, n).contains(MARK)) {
            return b == in ? null : b;
        }
        StringBuilder sb = new StringBuilder(256 * 1024);
        char[] buf = new char[16384];
        for (int r; (r = b.read(buf)) > 0; ) {
            sb.append(buf, 0, r);
            if (sb.length() > MAX) {
                L.i("whitelist inject: " + MARK + " too large, leave it");
                return new StringReader(sb.toString());
            }
        }
        return new StringReader(patch(sb.toString(), where));
    }

    /** 只在已有的 mss-whitelist 块末尾追加缺少的包，其它内容一个字节都不动。 */
    static String patch(String xml, String where) {
        int a = xml.indexOf(OPEN);
        int b = a < 0 ? -1 : xml.indexOf(CLOSE, a);
        if (a < 0 || b < 0) {
            L.i("whitelist inject: " + MARK + " has no " + OPEN + " block in " + where);
            return xml;
        }
        String block = xml.substring(a, b);
        List<String> pkgs = Config.packages();
        StringBuilder add = new StringBuilder();
        StringBuilder names = new StringBuilder();
        for (String pkg : pkgs) {
            if (block.contains("<name>" + pkg + "</name>")) {
                continue;
            }
            add.append("\n        <name>").append(pkg).append("</name>")
                    .append("\n        <attribute>").append(PkgList.WHITELIST_ATTRIBUTE).append("</attribute>");
            names.append(' ').append(pkg);
        }
        if (add.length() == 0) {
            L.i("whitelist inject: nothing to add in " + where);
            return xml;
        }
        add.append('\n').append("    ");
        L.i("whitelist inject: added" + names + " to mss-whitelist in " + where);
        return xml.substring(0, b) + add + xml.substring(b);
    }
}
