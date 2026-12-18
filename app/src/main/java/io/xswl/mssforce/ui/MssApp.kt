package io.xswl.mssforce.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import io.xswl.mssforce.Repo
import io.xswl.mssforce.glass.Aurora
import io.xswl.mssforce.glass.glassCard
import kotlinx.coroutines.delay

@Composable
fun MssApp() {
    MssTheme {
        val p = LocalPalette.current
        val bg = rememberLayerBackdrop()
        var screen by rememberSaveable { mutableStateOf("home") }
        var showInput by rememberSaveable { mutableStateOf(false) }
        var toast by remember { mutableStateOf<String?>(null) }

        LaunchedEffect(Unit) {
            Repo.messages.collect { toast = it }
        }
        LaunchedEffect(toast) {
            if (toast != null) {
                delay(2600)
                toast = null
            }
        }

        BackHandler(enabled = screen != "home" || showInput) {
            if (showInput) showInput = false else screen = "home"
        }

        Box(Modifier.fillMaxSize()) {
            // 背景层被录制为 bg，所有卡片都折射它
            Aurora(Modifier.fillMaxSize().layerBackdrop(bg))

            AnimatedContent(
                targetState = screen,
                transitionSpec = {
                    if (targetState == "pick") {
                        (slideInHorizontally { it / 3 } + fadeIn()) togetherWith (slideOutHorizontally { -it / 6 } + fadeOut())
                    } else {
                        (slideInHorizontally { -it / 6 } + fadeIn()) togetherWith (slideOutHorizontally { it / 3 } + fadeOut())
                    }
                },
                label = "screen",
            ) { s ->
                when (s) {
                    "pick" -> PickerScreen(bg, onDone = { screen = "home" })
                    else -> HomeScreen(bg, onPick = { screen = "pick" }, onInput = { showInput = true })
                }
            }

            InputDialog(bg, visible = showInput, onDismiss = { showInput = false })

            AnimatedVisibility(
                visible = toast != null,
                enter = slideInVertically { -it } + fadeIn() + scaleIn(initialScale = 0.9f),
                exit = slideOutVertically { -it } + fadeOut() + scaleOut(targetScale = 0.9f),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .windowInsetsPadding(WindowInsets.safeDrawing)
                    .padding(top = 8.dp, start = 20.dp, end = 20.dp),
            ) {
                val last = remember { mutableStateOf("") }
                toast?.let { last.value = it }
                Box(Modifier.glassCard(bg, p.surface, p.shadow, corner = 22.dp)) {
                    T(last.value, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), size = 14.sp, lineHeight = 20.sp)
                }
            }
        }
    }
}
