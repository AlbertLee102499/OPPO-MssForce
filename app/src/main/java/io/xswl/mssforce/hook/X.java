package io.xswl.mssforce.hook;

import java.lang.reflect.Executable;
import java.lang.reflect.Method;
import java.util.List;

import io.github.libxposed.api.XposedInterface;

/**
 * 把 libxposed 的 interceptor chain 包装成旧版 before/after 写法，方便从 XposedBridge 逐行迁移，
 * 也保证语义一致：
 * - before 里 setResult() 会跳过原方法（以及优先级更低的拦截器）；
 * - before 里改 args 会传给原方法；
 * - after 可以读写返回值；原方法抛异常时直接向上抛，不调用 after（旧代码的 after 都只处理正常返回）；
 * - before/after 自己抛的异常只记日志，不影响原方法，等同旧版 XC_MethodHook 的行为。
 */
final class X {
    private X() {
    }

    interface Before {
        void run(Param p) throws Throwable;
    }

    interface After {
        void run(Param p) throws Throwable;
    }

    static final class Param {
        final Executable method;
        final Object thisObject;
        final Object[] args;
        private Object result;
        private boolean returnEarly;

        Param(Executable method, Object thisObject, Object[] args) {
            this.method = method;
            this.thisObject = thisObject;
            this.args = args;
        }

        Object getResult() {
            return result;
        }

        void setResult(Object r) {
            result = r;
            returnEarly = true;
        }
    }

    static XposedInterface.HookHandle hook(Executable m, Before before, After after) {
        return ModuleMain.get().hook(m).intercept(chain -> {
            List<Object> a = chain.getArgs();
            Param p = new Param(chain.getExecutable(), chain.getThisObject(), a.toArray());
            if (before != null) {
                try {
                    before.run(p);
                } catch (Throwable t) {
                    L.e("before " + m.getName(), t);
                    p.returnEarly = false;
                }
                if (p.returnEarly) {
                    return p.result;
                }
            }
            Object res = chain.proceed(p.args);
            if (after == null) {
                return res;
            }
            p.result = res;
            try {
                after.run(p);
            } catch (Throwable t) {
                L.e("after " + m.getName(), t);
                return res;
            }
            return p.result;
        });
    }

    static XposedInterface.HookHandle before(Executable m, Before before) {
        return hook(m, before, null);
    }

    static XposedInterface.HookHandle after(Executable m, After after) {
        return hook(m, null, after);
    }

    /** 等同 XposedBridge.hookAllMethods：只看该类自己声明的同名方法。 */
    static int hookAll(Class<?> cls, String name, Before before, After after) {
        int n = 0;
        for (Method m : cls.getDeclaredMethods()) {
            if (m.getName().equals(name)) {
                try {
                    hook(m, before, after);
                    n++;
                } catch (Throwable t) {
                    L.e("hookAll " + cls.getName() + "#" + name, t);
                }
            }
        }
        return n;
    }

    /** classLoader 为 null 时使用 BootClassLoader，和旧版 XposedHelpers.findClass 一致。 */
    static Class<?> findClass(String name, ClassLoader cl) throws ClassNotFoundException {
        return Class.forName(name, false, cl);
    }

    static Method findMethod(String className, ClassLoader cl, String name, Class<?>... types) throws Exception {
        Method m = findClass(className, cl).getDeclaredMethod(name, types);
        m.setAccessible(true);
        return m;
    }

    static Object callStatic(Class<?> cls, String name) throws Exception {
        Method m = cls.getDeclaredMethod(name);
        m.setAccessible(true);
        return m.invoke(null);
    }
}
