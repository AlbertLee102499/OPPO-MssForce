package io.xswl.mssforce

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import io.github.libxposed.service.XposedService
import io.github.libxposed.service.XposedServiceHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** 模块 App 的全部状态：LSPosed 服务连接、强开列表、作用域。 */
object Repo : XposedServiceHelper.OnServiceListener {
    const val SYSTEM = "system"
    const val CLIENT = "com.oplus.smartmediacontroller"
    const val ATLAS = "com.oplus.atlas"
    const val EFFECT = "com.oplus.audio.effectcenter"

    /** 必须勾选的系统作用域，顺序即界面显示顺序。 */
    val REQUIRED = listOf(
        SYSTEM to "系统框架",
        CLIENT to "智能媒体控制（分轨面板）",
        ATLAS to "Atlas 音频服务",
        EFFECT to "音效中心",
    )

    data class ServiceInfo(val framework: String, val version: String, val api: Int)

    private lateinit var app: Application
    private val io = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var service: XposedService? = null

    private val _info = MutableStateFlow<ServiceInfo?>(null)
    val info: StateFlow<ServiceInfo?> = _info

    private val _packages = MutableStateFlow<List<String>>(emptyList())
    val packages: StateFlow<List<String>> = _packages

    private val _scope = MutableStateFlow<Set<String>>(emptySet())
    val scope: StateFlow<Set<String>> = _scope

    /** 已发起作用域申请、等待用户在 LSPosed 里确认的包名。 */
    private val _pending = MutableStateFlow<Set<String>>(emptySet())
    val pending: StateFlow<Set<String>> = _pending

    private val _mode = MutableStateFlow(PkgList.MODE_ASK)
    val mode: StateFlow<String> = _mode

    private val _impl = MutableStateFlow(PkgList.IMPL_DONOR)
    val impl: StateFlow<String> = _impl

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages

    fun init(application: Application) {
        app = application
        migrateLegacy()
        _packages.value = PkgList.parse(local().getString(PkgList.KEY, null))
        _mode.value = PkgList.normalizeMode(local().getString(PkgList.KEY_MODE, null))
        _impl.value = PkgList.normalizeImpl(local().getString(PkgList.KEY_IMPL, null))
        XposedServiceHelper.registerListener(this)
    }

    private fun local() = app.getSharedPreferences("mss_local", Context.MODE_PRIVATE)

    /** 1.9.x 把列表存在私有的 mss.xml 里，搬到新位置（1.10.0 存在 LSPosed 目录里的读不到）。 */
    private fun migrateLegacy() {
        val l = local()
        if (l.contains(PkgList.KEY)) return
        try {
            val old = app.getSharedPreferences(PkgList.GROUP, Context.MODE_PRIVATE)
            val raw = old.getString(PkgList.KEY, null) ?: return
            l.edit().putString(PkgList.KEY, PkgList.join(PkgList.parse(raw))).apply()
        } catch (_: Throwable) {
        }
    }

    private fun say(msg: String) {
        _messages.tryEmit(msg)
    }

    override fun onServiceBind(s: XposedService) {
        service = s
        io.launch {
            try {
                _info.value = ServiceInfo(s.frameworkName, s.frameworkVersion, s.apiVersion)
                // 以 LSPosed 里存的为准；那边还没有时把本地列表推过去
                val remote = s.getRemotePreferences(PkgList.GROUP)
                if (remote.contains(PkgList.KEY)) {
                    val list = PkgList.parse(remote.getString(PkgList.KEY, PkgList.DEFAULT))
                    _packages.value = list
                    local().edit().putString(PkgList.KEY, PkgList.join(list)).apply()
                } else {
                    remote.edit().putString(PkgList.KEY, PkgList.join(_packages.value)).apply()
                }
                if (remote.contains(PkgList.KEY_MODE)) {
                    val m = PkgList.normalizeMode(remote.getString(PkgList.KEY_MODE, null))
                    _mode.value = m
                    local().edit().putString(PkgList.KEY_MODE, m).apply()
                } else {
                    remote.edit().putString(PkgList.KEY_MODE, _mode.value).apply()
                }
                if (remote.contains(PkgList.KEY_IMPL)) {
                    val v = PkgList.normalizeImpl(remote.getString(PkgList.KEY_IMPL, null))
                    _impl.value = v
                    local().edit().putString(PkgList.KEY_IMPL, v).apply()
                } else {
                    remote.edit().putString(PkgList.KEY_IMPL, _impl.value).apply()
                }
                refreshScopeNow()
            } catch (t: Throwable) {
                say("读取 LSPosed 服务失败：${t.message}")
            }
        }
    }

    override fun onServiceDied(s: XposedService) {
        if (service === s) {
            service = null
            _info.value = null
        }
    }

    fun refreshScope() {
        io.launch { refreshScopeNow() }
    }

    private fun refreshScopeNow() {
        val s = service ?: return
        try {
            val now = s.scope.toSet()
            _scope.value = now
            _pending.value = _pending.value - now
        } catch (_: Throwable) {
        }
    }

    fun isInstalled(pkg: String): Boolean {
        if (pkg == SYSTEM) return true
        return try {
            app.packageManager.getApplicationInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }

    /** 整体替换列表（选择页"完成"、批量编辑）。新增的自动申请作用域，移除的自动撤销。 */
    fun setPackages(newList: List<String>) {
        val old = _packages.value
        val parsed = PkgList.parse(PkgList.join(newList))
        save(parsed)
        val added = parsed.filter { it !in old }
        val removed = old.filter { it !in parsed }
        io.launch {
            if (removed.isNotEmpty()) unscope(removed)
            if (added.isNotEmpty()) requestScopeNow(added)
        }
    }

    fun add(pkgs: List<String>): Int {
        val old = _packages.value
        val fresh = PkgList.parse(PkgList.join(pkgs)).filter { it !in old }
        if (fresh.isEmpty()) return 0
        setPackages(old + fresh)
        return fresh.size
    }

    fun remove(pkg: String) {
        setPackages(_packages.value - pkg)
    }

    private fun save(list: List<String>) {
        _packages.value = list
        val raw = PkgList.join(list)
        local().edit().putString(PkgList.KEY, raw).apply()
        val s = service
        if (s == null) {
            say("未连接 LSPosed，列表只存在本地，启用模块后会自动同步")
            return
        }
        if (_impl.value == PkgList.IMPL_WHITELIST) {
            say("白名单方式：修改列表后重启手机生效")
        }
        io.launch {
            try {
                s.getRemotePreferences(PkgList.GROUP).edit().putString(PkgList.KEY, raw).apply()
            } catch (t: Throwable) {
                say("同步到 LSPosed 失败：${t.message}")
            }
        }
    }

    fun setImpl(m: String) {
        val v = PkgList.normalizeImpl(m)
        if (v == _impl.value) return
        _impl.value = v
        local().edit().putString(PkgList.KEY_IMPL, v).apply()
        val s = service
        if (s == null) {
            say("未连接 LSPosed，设置只存在本地，启用模块后会自动同步")
            return
        }
        io.launch {
            try {
                s.getRemotePreferences(PkgList.GROUP).edit().putString(PkgList.KEY_IMPL, v).apply()
                say("已切换实现方式，重启手机后生效")
            } catch (t: Throwable) {
                say("同步到 LSPosed 失败：${t.message}")
            }
        }
    }

    fun setMode(m: String) {
        val v = PkgList.normalizeMode(m)
        if (v == _mode.value) return
        _mode.value = v
        local().edit().putString(PkgList.KEY_MODE, v).apply()
        val s = service
        if (s == null) {
            say("未连接 LSPosed，设置只存在本地，启用模块后会自动同步")
            return
        }
        io.launch {
            try {
                s.getRemotePreferences(PkgList.GROUP).edit().putString(PkgList.KEY_MODE, v).apply()
            } catch (t: Throwable) {
                say("同步到 LSPosed 失败：${t.message}")
            }
        }
    }

    /** 申请缺失的系统作用域。 */
    fun requestRequired() {
        io.launch {
            requestScopeNow(REQUIRED.map { it.first })
        }
    }

    fun requestScope(pkgs: List<String>) {
        io.launch { requestScopeNow(pkgs) }
    }

    private fun requestScopeNow(pkgs: List<String>) {
        val s = service
        if (s == null) {
            say("未连接 LSPosed，无法自动申请作用域")
            return
        }
        refreshScopeNow()
        val need = pkgs.filter { it !in _scope.value && isInstalled(it) }
        if (need.isEmpty()) return
        _pending.value = _pending.value + need
        try {
            s.requestScope(need, object : XposedService.OnScopeEventListener {
                override fun onScopeRequestApproved(approved: List<String>) {
                    _pending.value = _pending.value - approved.toSet()
                    refreshScope()
                    say("已勾选作用域：${approved.joinToString("、") { labelOf(it) }}，重启对应应用后生效")
                }

                override fun onScopeRequestFailed(message: String) {
                    _pending.value = _pending.value - need.toSet()
                    refreshScope()
                    say("作用域申请未通过：$message")
                }
            })
            say("已向 LSPosed 申请 ${need.size} 个作用域，请在 LSPosed 的通知里允许")
        } catch (t: Throwable) {
            _pending.value = _pending.value - need.toSet()
            say("申请作用域失败：${t.message}")
        }
    }

    private fun unscope(pkgs: List<String>) {
        val s = service ?: return
        val required = REQUIRED.map { it.first }.toSet()
        val drop = pkgs.filter { it in _scope.value && it !in required }
        if (drop.isEmpty()) return
        try {
            s.removeScope(drop)
            refreshScopeNow()
        } catch (t: Throwable) {
            say("取消作用域失败：${t.message}")
        }
    }

    fun labelOf(pkg: String): String {
        REQUIRED.firstOrNull { it.first == pkg }?.let { return it.second }
        return try {
            val pm = app.packageManager
            pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString()
        } catch (_: Throwable) {
            pkg
        }
    }

    // ---- 桌面图标 ----
    private fun alias() = ComponentName(app, "io.xswl.mssforce.Launcher")

    fun isIconHidden(): Boolean =
        app.packageManager.getComponentEnabledSetting(alias()) == PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    fun setIconHidden(hidden: Boolean) {
        app.packageManager.setComponentEnabledSetting(
            alias(),
            if (hidden) PackageManager.COMPONENT_ENABLED_STATE_DISABLED else PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
            PackageManager.DONT_KILL_APP,
        )
    }
}
