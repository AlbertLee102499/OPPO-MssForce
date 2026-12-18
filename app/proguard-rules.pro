-dontwarn io.github.libxposed.annotation.**
-adaptresourcefilecontents META-INF/xposed/java_init.list
-keep,allowoptimization public class * extends io.github.libxposed.api.XposedModule {
    public <init>();
}
# Hook 侧代码运行在其它进程里，并通过反射访问目标类，保留原名便于排查日志
-keep class io.xswl.mssforce.hook.** { *; }
