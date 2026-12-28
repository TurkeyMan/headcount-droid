package io.github.turkeyman.headcount.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** Line icons on a 16-unit grid, the same drawings the web client uses, plus the few only a phone needs. */
private val PATHS = mapOf(
    "attention" to "M8 2.5a3.5 3.5 0 0 0-3.5 3.5v2.2L3 10.5h10l-1.5-2.3V6A3.5 3.5 0 0 0 8 2.5ZM6.5 12.5a1.5 1.5 0 0 0 3 0",
    "team" to "M6 7.5a2.25 2.25 0 1 0 0-4.5 2.25 2.25 0 0 0 0 4.5ZM2 13c.3-2.2 1.9-3.5 4-3.5s3.7 1.3 4 3.5M10.5 7.2a2 2 0 1 0-.6-3.9M11.5 9.6c1.4.3 2.3 1.5 2.5 3.4",
    "chats" to "M2.5 4.5a2 2 0 0 1 2-2h7a2 2 0 0 1 2 2v4.5a2 2 0 0 1-2 2H7.5L4.5 13.5V11a2 2 0 0 1-2-2Z",
    "tickets" to "M3.5 3h9A1.5 1.5 0 0 1 14 4.5v7A1.5 1.5 0 0 1 12.5 13h-9A1.5 1.5 0 0 1 2 11.5v-7A1.5 1.5 0 0 1 3.5 3ZM5 8l2 2 4-4",
    "knowledge" to "M3 3.5A1.5 1.5 0 0 1 4.5 2H13v10H4.5A1.5 1.5 0 0 0 3 13.5ZM3 13.5A1.5 1.5 0 0 0 4.5 15H13M6 5.5h4",
    "settings" to "M2.5 4.5h5M10.5 4.5h3M2.5 11.5h3M8.5 11.5h5M9 3v3M7 10v3",
    "search" to "M7 12A5 5 0 1 0 7 2a5 5 0 0 0 0 10ZM10.8 10.8 14 14",
    "close" to "M4 4l8 8M12 4l-8 8",
    "back" to "M9.5 3.5 5 8l4.5 4.5",
    "forward" to "M6.5 3.5 11 8l-4.5 4.5",
    "down" to "M4.5 6.5 8 10l3.5-3.5",
    "more" to "M3.5 8h.01M8 8h.01M12.5 8h.01",
    "decision" to "M8 2.5 13.5 8 8 13.5 2.5 8ZM8 6v2.5M8 10.5h.01",
    "pull" to "M4.5 6a1.75 1.75 0 1 0 0-3.5 1.75 1.75 0 0 0 0 3.5ZM4.5 13.5a1.75 1.75 0 1 0 0-3.5 1.75 1.75 0 0 0 0 3.5ZM4.5 6v4M11.5 13.5a1.75 1.75 0 1 0 0-3.5 1.75 1.75 0 0 0 0 3.5ZM11.5 10V7a2 2 0 0 0-2-2H8",
    "session" to "M2.5 3.5h11v9h-11ZM5 6.5 7 8.5 5 10.5M8.5 10.5H11",
    "fable" to "M8 4.5C6.5 3.5 4.5 3.2 2.5 3.5v8.5c2-.3 4 0 5.5 1 1.5-1 3.5-1.3 5.5-1V3.5c-2-.3-4 0-5.5 1ZM8 4.5V13",
    "opus" to "M6 11.5V4l6-1.5V10M6 11.5a1.75 1.5 0 1 1-3.5 0 1.75 1.5 0 0 1 3.5 0ZM12 10a1.75 1.5 0 1 1-3.5 0 1.75 1.5 0 0 1 3.5 0Z",
    "sonnet" to "M3 4h10M3 6.5h7M3 9h10M3 11.5h7",
    "haiku" to "M5 4.5h6M3 8h10M5 11.5h6",
    "astra" to "M8 2.5l1.6 3.6 3.9.4-2.9 2.6.8 3.9L8 11l-3.4 2 .8-3.9L2.5 6.5l3.9-.4Z",
    "sol" to "M8 10.5a2.5 2.5 0 1 0 0-5 2.5 2.5 0 0 0 0 5ZM8 2v1.5M8 12.5V14M2 8h1.5M12.5 8H14M3.8 3.8l1 1M11.2 11.2l1 1M3.8 12.2l1-1M11.2 4.8l1-1",
    "terra" to "M8 11.5a3.5 3.5 0 1 0 0-7 3.5 3.5 0 0 0 0 7ZM2 10.5c-1.5-1.5 10.5-6.5 12-5",
    "luna" to "M12.5 9.5A5 5 0 1 1 6.5 3.5a4 4 0 0 0 6 6Z",
    "carbon" to "M8 2.5 12.8 5.25v5.5L8 13.5 3.2 10.75v-5.5Z",
    "neon" to "M5 13V3l6 10V3",
    "hydrogen" to "M8 13.5a5.5 5.5 0 1 0 0-11 5.5 5.5 0 0 0 0 11ZM8 8h.01",
    // Only here: sending, the views that are open, a tick.
    "cost" to "M2.5 13.5h11M4 13.5v-4h2v4M7 13.5v-10h2v10M10 13.5v-7h2v7",
    "gauge" to "M2.5 11a5.5 5.5 0 1 1 11 0M8 11l2.5-3.5",
    "file" to "M4.5 2.5h4.5l3 3v8h-7.5ZM9 2.5v3h3",
    "rest" to "M3 4h4.5L3 9.5h4.5M9.5 8h3.5l-3.5 4.5h3.5",
    "handover" to "M2.5 5.5h10l-2.5-2.5M13.5 10.5h-10l2.5 2.5",
    "shield" to "M8 2 3 4v3.5c0 3.2 2.1 5.4 5 6.5 2.9-1.1 5-3.3 5-6.5V4Z",
    "plus" to "M8 3v10M3 8h10",
    "send" to "M8 13V3M3.5 7.5 8 3l4.5 4.5",
    "views" to "M5 2.5h8.5V11M2.5 5h8.5v8.5H2.5Z",
    "check" to "M3.5 8.5 6.5 11.5 12.5 4.5",
)

private val vectors = mutableMapOf<String, ImageVector>()

private fun vector(name: String): ImageVector = vectors.getOrPut(name) {
    ImageVector.Builder(name, 16.dp, 16.dp, 16f, 16f).addPath(
        pathData = PathParser().parsePathString(PATHS[name] ?: PATHS.getValue("more")).toNodes(),
        stroke = SolidColor(Color.Black), strokeLineWidth = 1.4f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

/** An icon by name, in [tint]. It says nothing to a screen reader: whatever holds it carries the words. */
@Composable
fun Icon(name: String, tint: Color, modifier: Modifier = Modifier, size: Dp = 20.dp) {
    Image(rememberVectorPainter(vector(name)), contentDescription = null, modifier = modifier.size(size), colorFilter = ColorFilter.tint(tint))
}
