package ir.metromax.ui.map

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** The view holds the requested destination. A drag takes over exactly where the user sees it. */
internal class CameraMotion(private val view: MapViewState, private val scope: CoroutineScope) {
    private var job: Job? = null
    var frame by mutableStateOf<ViewPlacement?>(null)
        private set
    var minimum by mutableFloatStateOf(0f)
        private set
    var arrival by mutableStateOf<Offset?>(null)
        private set
    var ripple by mutableFloatStateOf(0f)
        private set

    fun stop() {
        job?.cancel()
        frame?.let {
            view.follow = false
            view.scale = it.scale
            view.offset = it.offset
        }
        frame = null
        arrival = null
    }

    fun move(
        offset: () -> Offset, reduced: Boolean, duration: Int = 290, highlight: Offset? = null,
        change: () -> Unit,
    ) {
        val from = frame ?: ViewPlacement(view.scale, offset())
        job?.cancel()
        arrival = null
        change()
        val to = ViewPlacement(view.scale, offset())
        if (reduced || from.scale <= 0f || to.scale <= 0f) {
            frame = null
            return
        }
        minimum = minOf(from.scale, to.scale)
        frame = from
        job = scope.launch {
            if (from != to) {
                animate(
                    0f,
                    1f,
                    animationSpec = tween(duration, easing = FastOutSlowInEasing)
                ) { t, _ ->
                    frame = cameraAt(from, to, t)
                }
            }
            frame = null
            if (highlight != null) {
                ripple = 0f
                arrival = highlight
                animate(0f, 1f, animationSpec = tween(480)) { t, _ -> ripple = t }
                arrival = null
            }
        }
    }
}
