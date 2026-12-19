package io.github.turkeyman.headcount.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.turkeyman.headcount.theme.Hc

/** An image to look at: its id, and the name it was attached under. */
data class Viewed(val id: String, val name: String)

/**
 * The images of one conversation, one at a time over the whole screen. A swipe goes to the one before or after;
 * two fingers, or a double tap, look closer, and while closer a drag moves about the image and does not turn the
 * page. Back, or the close button, puts it away. It is a window of its own, so it covers the bar of the view under it.
 */
@Composable
fun ImageViewer(images: List<Viewed>, first: String, fetch: suspend (String) -> ByteArray?, onClose: () -> Unit) {
    val pages = rememberPagerState(initialPage = images.indexOfFirst { it.id == first }.coerceAtLeast(0)) { images.size }
    // One closer look is held for the page in view, and let go when the page turns.
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(pages.currentPage) { scale = 1f; offset = Offset.Zero }

    Dialog(onClose, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(pages, Modifier.fillMaxSize(), userScrollEnabled = scale == 1f, pageSpacing = 16.dp) { page ->
            val shown = page == pages.currentPage
            val picture = rememberPicture(images[page].id, fetch, 2160)
            Box(Modifier.fillMaxSize().clipToBounds()
                .pointerInput(Unit) {
                    detectTapGestures(onDoubleTap = { if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f })
                }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val event = awaitPointerEvent()
                            // One finger on an image at its own size is the pager's, to turn the page.
                            if (event.changes.size > 1 || scale > 1f) {
                                scale = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                                val reach = Offset(size.width * (scale - 1f) / 2f, size.height * (scale - 1f) / 2f)
                                val moved = offset + event.calculatePan()
                                offset = Offset(moved.x.coerceIn(-reach.x, reach.x), moved.y.coerceIn(-reach.y, reach.y))
                                event.changes.forEach { if (it.positionChanged()) it.consume() }
                            }
                        } while (event.changes.any { it.pressed })
                    }
                }, contentAlignment = Alignment.Center) {
                if (picture == null) T("Loading…", color = Color.White.copy(alpha = 0.7f))
                else Image(picture, images[page].name, Modifier.fillMaxSize().graphicsLayer {
                    if (shown) { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y }
                }, contentScale = ContentScale.Fit)
            }
        }
        Row(Modifier.fillMaxWidth().background(Color.Black.copy(alpha = 0.55f)).windowInsetsPadding(WindowInsets.systemBars).padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                T(images[pages.currentPage].name.ifEmpty { images[pages.currentPage].id }, style = Hc.type.strong, color = Color.White)
                T("${pages.currentPage + 1} of ${images.size}", style = Hc.type.tiny, color = Color.White.copy(alpha = 0.7f))
            }
            IconButton("close", "Close", tint = Color.White, onTap = onClose)
        }
    }
    }
}
