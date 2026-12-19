package io.xswl.mssforce.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.xswl.mssforce.BuildConfig
import io.xswl.mssforce.Repo
import io.xswl.mssforce.glass.GlassCard
import io.xswl.mssforce.glass.GlassCircle
import io.xswl.mssforce.glass.Hairline
import io.xswl.mssforce.glass.LiquidButton
import io.xswl.mssforce.glass.LiquidToggle

@Composable
fun HomeScreen(bg: LayerBackdrop, onPick: () -> Unit, onInput: () -> Unit) {
    val p = LocalPalette.current
    val content = rememberLayerBackdrop()
    val front = rememberCombinedBackdrop(bg, content)
    val info by Repo.info.collectAsState()
    val pkgs by Repo.packages.collectAsState()
    val scope by Repo.scope.collectAsState()
    val pending by Repo.pending.collectAsState()
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .layerBackdrop(content),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = top + 28.dp, bottom = bottom + 112.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item { Header() }
            item { StatusCard(bg, info, scope, pending) }
            item {
                Row(Modifier.padding(start = 6.dp, top = 6.dp), verticalAlignment = Alignment.Bottom) {
                    T("强开的应用", size = 20.sp, weight = FontWeight.SemiBold)
                    Spacer(Modifier.width(8.dp))
                    T("${pkgs.size}", size = 15.sp, color = p.textDim, modifier = Modifier.padding(bottom = 2.dp))
                }
            }
            item {
                GlassCard(bg) {
                    if (pkgs.isEmpty()) {
                        Column(Modifier.padding(22.dp)) {
                            T("还没有应用", size = 16.sp, weight = FontWeight.Medium)
                            Spacer(Modifier.height(4.dp))
                            T("点下方「添加应用」，选好后会自动向 LSPosed 申请作用域。", size = 13.sp, color = p.textDim, lineHeight = 19.sp)
                        }
                    } else {
                        pkgs.sortedBy { it }.forEachIndexed { i, pkg ->
                            if (i > 0) Hairline()
                            AppRow(bg, pkg, scope, pending, connected = info != null)
                        }
                    }
                }
            }
            item { ImplCard(bg) }
            item { ModeCard(bg) }
            item { TipsCard(bg) }
            item { SettingsCard(bg) }
            item {
                T(
                    "液态玻璃效果基于 Kyant0/Backdrop（Apache-2.0）",
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    size = 11.sp,
                    color = p.textFaint,
                )
            }
        }

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottom + 18.dp, start = 18.dp, end = 18.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LiquidButton(onClick = onPick, backdrop = front, tint = p.accent) {
                Glyph(Icons.Plus, Color.White, size = 18.dp)
                T("添加应用", color = Color.White, size = 16.sp, weight = FontWeight.SemiBold)
            }
            LiquidButton(onClick = onInput, backdrop = front, surfaceColor = p.surface) {
                Glyph(Icons.Edit, p.text, size = 18.dp)
                T("输入包名", size = 16.sp, weight = FontWeight.Medium)
            }
        }
    }
}

@Composable
private fun Header() {
    val p = LocalPalette.current
    Column(Modifier.padding(start = 6.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(Icons.Wave, p.accent, size = 30.dp)
            Spacer(Modifier.width(10.dp))
            T("声音分轨", size = 34.sp, weight = FontWeight.Bold)
        }
        Spacer(Modifier.height(4.dp))
        T("让不在白名单里的应用也能用 OPPO 声音分轨 · v${BuildConfig.VERSION_NAME}", size = 13.sp, color = p.textDim)
    }
}

@Composable
private fun StatusCard(bg: Backdrop, info: Repo.ServiceInfo?, scope: Set<String>, pending: Set<String>) {
    val p = LocalPalette.current
    GlassCard(bg) {
        Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).clip(CircleShape).background(if (info != null) p.ok else p.danger))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                T(if (info != null) "模块已激活" else "模块未激活", size = 17.sp, weight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                T(
                    if (info != null) "${info.framework} ${info.version} · API ${info.api}"
                    else "在 LSPosed 中启用本模块，然后重新打开这里",
                    size = 13.sp,
                    color = p.textDim,
                )
            }
        }
        Hairline()
        val missing = Repo.REQUIRED.filter { it.first !in scope && Repo.isInstalled(it.first) }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            T("系统作用域", size = 13.sp, color = p.textDim, weight = FontWeight.Medium)
            for ((pkg, label) in Repo.REQUIRED) {
                val installed = Repo.isInstalled(pkg)
                val state = when {
                    !installed -> "未安装" to p.textFaint
                    pkg in scope -> "已勾选" to p.ok
                    pkg in pending -> "等待确认" to p.accent
                    info == null -> "未知" to p.textFaint
                    else -> "未勾选" to p.warn
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Glyph(if (pkg in scope) Icons.Check else Icons.Warning, state.second, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    T(label, Modifier.weight(1f), size = 15.sp, maxLines = 1)
                    T(state.first, size = 13.sp, color = state.second)
                }
            }
        }
        if (info != null && missing.isNotEmpty()) {
            Box(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 16.dp, top = 2.dp)) {
                LiquidButton(onClick = { Repo.requestRequired() }, backdrop = bg, tint = p.warn, modifier = Modifier.fillMaxWidth()) {
                    Glyph(Icons.Shield, Color.White, size = 18.dp)
                    T("一键申请缺少的作用域", color = Color.White, size = 15.sp, weight = FontWeight.SemiBold)
                }
            }
        } else {
            Spacer(Modifier.height(6.dp))
        }
    }
}

@Composable
private fun AppRow(bg: Backdrop, pkg: String, scope: Set<String>, pending: Set<String>, connected: Boolean) {
    val p = LocalPalette.current
    val entry by rememberEntry(pkg)
    Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        AppIcon(pkg, 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            T(if (entry.installed) entry.label else "未安装", size = 16.sp, weight = FontWeight.Medium, maxLines = 1,
                color = if (entry.installed) p.text else p.textDim)
            Spacer(Modifier.height(2.dp))
            T(pkg, size = 12.sp, color = p.textDim, maxLines = 1)
            Spacer(Modifier.height(6.dp))
            val (text, color, action) = when {
                !entry.installed -> Triple("未安装", p.textFaint, null)
                pkg in scope -> Triple("作用域已勾选", p.ok, null)
                pkg in pending -> Triple("等待在 LSPosed 中确认", p.accent, null)
                !connected -> Triple("模块未激活", p.textFaint, null)
                else -> Triple("未勾选作用域 · 点此申请", p.warn, { Repo.requestScope(listOf(pkg)) })
            }
            Badge(text, color, action)
        }
        Spacer(Modifier.width(8.dp))
        GlassCircle(bg, onClick = { Repo.remove(pkg) }, size = 34.dp) {
            Glyph(Icons.Close, p.textDim, size = 16.dp)
        }
    }
}

@Composable
fun Badge(text: String, color: Color, onClick: (() -> Unit)? = null) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.16f))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        T(text, size = 11.sp, color = color, weight = FontWeight.Medium, maxLines = 1)
    }
}

@Composable
fun AppIcon(pkg: String, size: androidx.compose.ui.unit.Dp) {
    val p = LocalPalette.current
    val icon by rememberIcon(pkg)
    val shape = RoundedCornerShape(size * 0.28f)
    Box(Modifier.size(size).clip(shape).background(p.hairline), contentAlignment = Alignment.Center) {
        icon?.let { Image(it, null, Modifier.size(size)) }
    }
}

@Composable
private fun ChoiceCard(bg: Backdrop, title: String, note: String?, options: List<Triple<String, String, String>>, selected: String, onSelect: (String) -> Unit) {
    val p = LocalPalette.current
    GlassCard(bg, lens = false) {
        Column(Modifier.padding(top = 18.dp, bottom = 6.dp)) {
            T(title, Modifier.padding(horizontal = 20.dp), size = 15.sp, weight = FontWeight.SemiBold)
            if (note != null) {
                Spacer(Modifier.height(4.dp))
                T(note, Modifier.padding(horizontal = 20.dp), size = 12.sp, color = p.textDim, lineHeight = 17.sp)
            }
            Spacer(Modifier.height(6.dp))
            options.forEachIndexed { i, (key, name, desc) ->
                if (i > 0) Hairline()
                Row(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(key) }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        T(name, size = 15.sp, weight = FontWeight.Medium)
                        Spacer(Modifier.height(2.dp))
                        T(desc, size = 12.sp, color = p.textDim, lineHeight = 17.sp)
                    }
                    Spacer(Modifier.width(12.dp))
                    RadioDot(selected == key)
                }
            }
        }
    }
}

@Composable
private fun ImplCard(bg: Backdrop) {
    val impl by Repo.impl.collectAsState()
    ChoiceCard(
        bg,
        title = "实现方式",
        note = "切换后重新打开对应应用即可，不用重启",
        options = listOf(
            Triple(io.xswl.mssforce.PkgList.IMPL_WHITELIST, "写入系统白名单（推荐）", "把应用写进系统多媒体名单的分轨白名单，由系统原生处理：每个应用独立开关，退出应用后自动关闭"),
            Triple(io.xswl.mssforce.PkgList.IMPL_DONOR, "借用哔哩哔哩", "把强开的应用伪装成白名单里的哔哩哔哩；所有强开应用共用一个分轨开关，白名单方式不生效时再用"),
        ),
        selected = impl,
        onSelect = { Repo.setImpl(it) },
    )
}

@Composable
private fun ModeCard(bg: Backdrop) {
    val impl by Repo.impl.collectAsState()
    if (impl == io.xswl.mssforce.PkgList.IMPL_WHITELIST) return
    ModeCardContent(bg)
}

@Composable
private fun ModeCardContent(bg: Backdrop) {
    val mode by Repo.mode.collectAsState()
    ChoiceCard(
        bg,
        title = "打开强开的应用时",
        note = null,
        options = listOf(
            Triple(io.xswl.mssforce.PkgList.MODE_ASK, "每次询问", "开始播放时先关闭分轨，弹通知让你选是否开启"),
            Triple(io.xswl.mssforce.PkgList.MODE_MANUAL, "不提示，手动开启", "开始播放时关闭分轨，在分轨面板拖动滑条才开启"),
            Triple(io.xswl.mssforce.PkgList.MODE_AUTO, "旧版行为", "不做任何拦截；系统会认为分轨一直开着，可能每次自动开启"),
        ),
        selected = mode,
        onSelect = { Repo.setMode(it) },
    )
}

@Composable
private fun RadioDot(on: Boolean) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (on) p.accent else p.hairline),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Box(Modifier.size(8.dp).clip(CircleShape).background(Color.White))
    }
}

@Composable
private fun TipsCard(bg: Backdrop) {
    val p = LocalPalette.current
    GlassCard(bg, lens = false) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            T("使用方法", size = 15.sp, weight = FontWeight.SemiBold)
            val impl by Repo.impl.collectAsState()
            val lines = if (impl == io.xswl.mssforce.PkgList.IMPL_WHITELIST) listOf(
                "添加应用后会自动向 LSPosed 申请作用域，在 LSPosed 的通知里点允许",
                "强行停止该应用后重新打开，增删应用不用重启手机",
                "播放时用系统自带的声音分轨入口开启；退出应用后系统会自动关闭",
            ) else listOf(
                "添加应用后会自动向 LSPosed 申请作用域，在 LSPosed 的通知里点允许",
                "强行停止该应用后重新打开",
                "开始播放时会弹通知询问是否开启分轨；也可以在分轨面板拖动滑条开启",
            )
            lines.forEachIndexed { i, s ->
                Row {
                    T("${i + 1}", Modifier.width(18.dp), size = 13.sp, color = p.accent, weight = FontWeight.Bold)
                    T(s, size = 13.sp, color = p.textDim, lineHeight = 19.sp)
                }
            }
        }
    }
}

@Composable
private fun SettingsCard(bg: Backdrop) {
    var hidden by remember { mutableStateOf(Repo.isIconHidden()) }
    GlassCard(bg, lens = false) {
        Row(Modifier.padding(horizontal = 20.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T("隐藏桌面图标", size = 16.sp, weight = FontWeight.Medium)
                Spacer(Modifier.height(2.dp))
                T("隐藏后从 LSPosed 的模块页打开", size = 12.sp, color = LocalPalette.current.textDim)
            }
            LiquidToggle(
                selected = { hidden },
                onSelect = {
                    hidden = it
                    Repo.setIconHidden(it)
                },
                backdrop = bg,
            )
        }
    }
}
