package io.xswl.mssforce.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toBitmap
import io.xswl.mssforce.PkgList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class AppEntry(val pkg: String, val label: String, val system: Boolean, val installed: Boolean = true)

object AppInfoCache {
    private val labels = LruCache<String, AppEntry>(600)
    private val icons = LruCache<String, ImageBitmap>(160)

    fun peek(pkg: String): AppEntry? = labels.get(pkg)
    fun peekIcon(pkg: String): ImageBitmap? = icons.get(pkg)

    fun entry(ctx: Context, pkg: String): AppEntry {
        labels.get(pkg)?.let { return it }
        val pm = ctx.packageManager
        val e = try {
            val ai = pm.getApplicationInfo(pkg, 0)
            AppEntry(pkg, ai.loadLabel(pm).toString().trim().ifEmpty { pkg }, ai.flags and ApplicationInfo.FLAG_SYSTEM != 0)
        } catch (_: Throwable) {
            AppEntry(pkg, pkg, system = false, installed = false)
        }
        labels.put(pkg, e)
        return e
    }

    fun icon(ctx: Context, pkg: String): ImageBitmap? {
        icons.get(pkg)?.let { return it }
        return try {
            val px = (44 * ctx.resources.displayMetrics.density).toInt()
            val bmp = ctx.packageManager.getApplicationIcon(pkg).toBitmap(px, px).asImageBitmap()
            icons.put(pkg, bmp)
            bmp
        } catch (_: Throwable) {
            null
        }
    }

    suspend fun installed(ctx: Context): List<AppEntry> = withContext(Dispatchers.IO) {
        val pm = ctx.packageManager
        pm.getInstalledApplications(0)
            .asSequence()
            .filter { it.packageName != PkgList.MODULE && it.packageName != PkgList.DONOR }
            .map { ai ->
                labels.get(ai.packageName) ?: AppEntry(
                    ai.packageName,
                    runCatching { ai.loadLabel(pm).toString().trim() }.getOrNull().orEmpty().ifEmpty { ai.packageName },
                    ai.flags and ApplicationInfo.FLAG_SYSTEM != 0,
                ).also { labels.put(ai.packageName, it) }
            }
            .sortedBy { it.label.lowercase() }
            .toList()
    }
}

@Composable
fun rememberEntry(pkg: String): State<AppEntry> {
    val ctx = LocalContext.current
    return produceState(AppInfoCache.peek(pkg) ?: AppEntry(pkg, pkg, false), pkg) {
        value = withContext(Dispatchers.IO) { AppInfoCache.entry(ctx, pkg) }
    }
}

@Composable
fun rememberIcon(pkg: String): State<ImageBitmap?> {
    val ctx = LocalContext.current
    return produceState(AppInfoCache.peekIcon(pkg), pkg) {
        if (value == null) value = withContext(Dispatchers.IO) { AppInfoCache.icon(ctx, pkg) }
    }
}
