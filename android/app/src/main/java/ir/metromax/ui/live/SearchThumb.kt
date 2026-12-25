package ir.metromax.ui.live

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/** Read layout only during drawing. The end padding reserves space even with the keyboard open. */
internal fun Modifier.searchThumb(state: LazyListState, tint: Color) = drawWithContent {
    drawContent()
    val info = state.layoutInfo
    val items = info.visibleItemsInfo
    if (items.isEmpty() || (!state.canScrollBackward && !state.canScrollForward)) return@drawWithContent
    val first = items.first()
    val last = items.last()
    val start = first.index + ((info.viewportStartOffset - first.offset).toFloat() /
        first.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    val end = last.index + ((info.viewportEndOffset - last.offset).toFloat() /
        last.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    val width = 3.dp.toPx()
    val track = (size.height - width * 2).coerceAtLeast(0f)
    val height = (track * (end - start) / info.totalItemsCount.coerceAtLeast(1))
        .coerceAtLeast(22.dp.toPx()).coerceAtMost(track)
    val fraction = when {
        !state.canScrollBackward -> 0f
        !state.canScrollForward -> 1f
        else -> start / (info.totalItemsCount - end + start).coerceAtLeast(0.001f)
    }
    val x = if (layoutDirection == LayoutDirection.Rtl) width else size.width - width * 2
    drawRoundRect(tint, Offset(x, width + fraction * (track - height)), Size(width, height), CornerRadius(width))
}
