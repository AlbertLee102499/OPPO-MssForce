package io.xswl.mssforce.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.Shadow
import com.kyant.shapes.Capsule
import io.xswl.mssforce.Repo
import io.xswl.mssforce.glass.GlassCircle
import io.xswl.mssforce.glass.LiquidButton
import io.xswl.mssforce.glass.LiquidToggle
import io.xswl.mssforce.glass.glassCard

@Composable
fun PickerScreen(bg: LayerBackdrop, onDone: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val content = rememberLayerBackdrop()
    val front = rememberCombinedBackdrop(bg, content)
    val current by Repo.packages.collectAsState()
    val selected = remember { mutableStateListOf<String>().apply { addAll(current) } }
    // 排序和"系统应用里也显示已选的"都按进入页面时的列表算，点选时条目不跳位置
    val initial = remember { current.toSet() }
    var query by rememberSaveable { mutableStateOf("") }
    var showSystem by rememberSaveable { mutableStateOf(false) }
    val all by produceState<List<AppEntry>?>(null) { value = AppInfoCache.installed(ctx) }

    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val shown = remember(all, query, showSystem) {
        val q = query.trim().lowercase()
        val list = (all ?: emptyList()).filter { e ->
            (showSystem || !e.system || e.pkg in initial) &&
                (q.isEmpty() || e.label.lowercase().contains(q) || e.pkg.lowercase().contains(q))
        }
        // 已选的排前面；列表里有但没安装的手填包名也显示出来，方便取消
        val missing = initial.filter { s -> all?.none { it.pkg == s } == true }
            .map { AppEntry(it, it, system = false, installed = false) }
            .filter { q.isEmpty() || it.pkg.lowercase().contains(q) }
        val (sel, rest) = (missing + list).partition { it.pkg in initial }
        sel + rest
    }

    Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier
                .fillMaxSize()
                .layerBackdrop(content),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = top + 136.dp, bottom = bottom + 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (all == null) {
                item { T("正在读取应用列表…", Modifier.padding(16.dp), color = p.textDim) }
            } else if (shown.isEmpty()) {
                item { T("没有匹配的应用", Modifier.padding(16.dp), color = p.textDim) }
            }
            items(shown, key = { it.pkg }) { e ->
                val on = e.pkg in selected
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glassCard(bg, if (on) p.surfaceSelected else p.surface, p.shadow, corner = 22.dp, lens = false)
                        .clickable(remember { MutableInteractionSource() }, indication = null) {
                            if (on) selected.remove(e.pkg) else selected.add(e.pkg)
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(e.pkg, 42.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        T(e.label, size = 15.sp, weight = FontWeight.Medium, maxLines = 1,
                            color = if (e.installed) p.text else p.textDim)
                        Spacer(Modifier.height(2.dp))
                        T(if (e.installed) e.pkg else "${e.pkg} · 未安装", size = 12.sp, color = p.textDim, maxLines = 1)
                    }
                    Spacer(Modifier.width(10.dp))
                    CheckDot(on)
                }
            }
        }

        // 顶部：返回 + 搜索 + 系统应用开关，折射下面滚动的列表
        Column(
            Modifier
                .fillMaxWidth()
                .padding(top = top + 10.dp, start = 16.dp, end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                GlassCircle(front, onClick = onDone, size = 48.dp) {
                    io.xswl.mssforce.ui.Glyph(Icons.Back, p.text, size = 22.dp)
                }
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier
                        .weight(1f)
                        .height(48.dp)
                        .drawBackdrop(
                            backdrop = front,
                            shape = { Capsule() },
                            effects = {
                                vibrancy()
                                blur(10.dp.toPx())
                                lens(10.dp.toPx(), 20.dp.toPx())
                            },
                            shadow = { Shadow(radius = 16.dp, color = p.shadow) },
                            onDrawSurface = { drawRect(p.surface) },
                        )
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(Icons.Search, p.textDim, size = 18.dp)
                    Spacer(Modifier.width(10.dp))
                    Box(Modifier.weight(1f)) {
                        if (query.isEmpty()) T("搜索应用名或包名", color = p.textFaint, size = 15.sp)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(color = p.text, fontSize = 15.sp),
                            cursorBrush = SolidColor(p.accent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
            Row(
                Modifier
                    .glassCard(front, p.surface, p.shadow, corner = 24.dp, lens = true)
                    .padding(start = 18.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                T("显示系统应用", Modifier.weight(1f), size = 15.sp)
                T("已选 ${selected.size}", size = 13.sp, color = p.textDim)
                Spacer(Modifier.width(12.dp))
                LiquidToggle(selected = { showSystem }, onSelect = { showSystem = it }, backdrop = front)
            }
        }

        LiquidButton(
            onClick = {
                Repo.setPackages(selected.toList())
                onDone()
            },
            backdrop = front,
            tint = p.accent,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = bottom + 18.dp),
        ) {
            Glyph(Icons.Check, Color.White, size = 18.dp)
            T("完成", color = Color.White, size = 16.sp, weight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun CheckDot(on: Boolean) {
    val p = LocalPalette.current
    Box(
        Modifier
            .size(26.dp)
            .clip(CircleShape)
            .then(
                if (on) Modifier.background(p.accent)
                else Modifier.border(1.5.dp, p.textFaint, CircleShape)
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (on) Glyph(Icons.Check, Color.White, size = 16.dp)
    }
}
