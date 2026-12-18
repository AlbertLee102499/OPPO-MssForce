package io.xswl.mssforce.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.LayerBackdrop
import io.xswl.mssforce.PkgList
import io.xswl.mssforce.Repo
import io.xswl.mssforce.glass.LiquidButton
import io.xswl.mssforce.glass.glassCard

@Composable
fun InputDialog(bg: LayerBackdrop, visible: Boolean, onDismiss: () -> Unit) {
    val p = LocalPalette.current
    AnimatedVisibility(visible, enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = if (p.dark) 0.45f else 0.22f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)
                .imePadding(),
            contentAlignment = Alignment.Center,
        ) {
            var text by rememberSaveable { mutableStateOf("") }
            var error by remember { mutableStateOf<String?>(null) }
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

            Column(
                Modifier
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .animateEnterExit(enter = scaleIn(initialScale = 0.92f), exit = scaleOut(targetScale = 0.92f))
                    .glassCard(bg, p.surface, p.shadow, corner = 32.dp)
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .padding(22.dp),
            ) {
                T("输入包名", size = 20.sp, weight = FontWeight.SemiBold)
                Spacer(Modifier.height(4.dp))
                T("可以一次填多个，用换行或逗号分隔。添加后会自动申请作用域。", size = 13.sp, color = p.textDim, lineHeight = 19.sp)
                Spacer(Modifier.height(14.dp))
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 96.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(p.hairline)
                        .padding(14.dp),
                ) {
                    if (text.isEmpty()) T("com.example.app", color = p.textFaint, size = 15.sp)
                    BasicTextField(
                        value = text,
                        onValueChange = { text = it; error = null },
                        textStyle = TextStyle(color = p.text, fontSize = 15.sp, lineHeight = 22.sp),
                        cursorBrush = SolidColor(p.accent),
                        modifier = Modifier.fillMaxWidth().focusRequester(focus),
                    )
                }
                error?.let {
                    Spacer(Modifier.height(8.dp))
                    T(it, size = 13.sp, color = p.danger)
                }
                Spacer(Modifier.height(18.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LiquidButton(onClick = onDismiss, backdrop = bg, surfaceColor = p.surface, modifier = Modifier.weight(1f)) {
                        T("取消", size = 16.sp, weight = FontWeight.Medium)
                    }
                    LiquidButton(
                        onClick = {
                            val raw = text.trim()
                            val parsed = PkgList.parse(raw)
                            when {
                                raw.isEmpty() -> error = "先输入包名"
                                parsed.isEmpty() && raw.contains(PkgList.DONOR) -> error = "哔哩哔哩是内部借用的白名单应用，不能加入"
                                parsed.isEmpty() -> error = "包名格式不对，例如 com.example.app"
                                else -> {
                                    val n = Repo.add(parsed)
                                    if (n == 0) {
                                        error = "已经在列表里了"
                                    } else {
                                        text = ""
                                        onDismiss()
                                    }
                                }
                            }
                        },
                        backdrop = bg,
                        tint = p.accent,
                        modifier = Modifier.weight(1f),
                    ) {
                        T("添加", color = Color.White, size = 16.sp, weight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}
