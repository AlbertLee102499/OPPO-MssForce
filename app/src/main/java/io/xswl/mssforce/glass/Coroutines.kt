// Adapted from Kyant0/Backdrop catalog (Apache License 2.0)
package io.xswl.mssforce.glass

import androidx.compose.runtime.withFrameNanos

suspend fun awaitFrame() {
    withFrameNanos { }
}
