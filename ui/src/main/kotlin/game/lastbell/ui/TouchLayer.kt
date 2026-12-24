package game.lastbell.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Composable
internal fun BoxScope.TouchLayer(controls: Controls) {
    Box(
        Modifier.fillMaxSize().pointerInput(controls) {
            detectDragGestures { change, drag ->
                change.consume()
                controls.look(drag.x / density, drag.y / density)
            }
        },
    )
    MoveStick(controls, Modifier.align(Alignment.BottomStart).fillMaxWidth(0.42f).fillMaxHeight(0.72f))
    Box(Modifier.align(Alignment.BottomEnd).padding(end = 28.dp, bottom = 24.dp).size(230.dp, 190.dp)) {
        ActionButton("Skok", 92.dp, Modifier.align(Alignment.BottomEnd), controls::pressJump) { jumpGlyph() }
        ActionButton("Úder", 74.dp, Modifier.align(Alignment.BottomStart).padding(start = 40.dp), controls::pressAttack) { hookGlyph() }
        ActionButton("Úhyb", 66.dp, Modifier.align(Alignment.TopEnd).padding(end = 4.dp), controls::pressDodge) { dodgeGlyph() }
    }
}

/** Floating stick: it appears wherever the left thumb lands. */
@Composable
private fun MoveStick(controls: Controls, modifier: Modifier) {
    var origin by remember { mutableStateOf<Offset?>(null) }
    var knob by remember { mutableStateOf(Offset.Zero) }
    Canvas(
        modifier.pointerInput(controls) {
            val reach = STICK_REACH.toPx()
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                origin = down.position
                knob = Offset.Zero
                try {
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) break
                        change.consume()
                        val pull = change.position - down.position
                        val far = pull.getDistance()
                        knob = if (far > reach) pull * (reach / far) else pull
                        controls.move(knob.x / reach, -knob.y / reach)
                    }
                } finally {
                    origin = null
                    controls.move(0f, 0f)
                }
            }
        },
    ) {
        val rest = Offset(112.dp.toPx(), size.height - 104.dp.toPx())
        val at = origin ?: rest
        val alpha = if (origin == null) 0.35f else 0.8f
        drawCircle(Palette.Deep, STICK_REACH.toPx(), at, alpha * 0.45f)
        drawCircle(Palette.Sand, STICK_REACH.toPx(), at, alpha, Stroke(2.dp.toPx()))
        drawCircle(Palette.Sand, 26.dp.toPx(), if (origin == null) at else at + knob, alpha)
    }
}

/** Fires on touch down, not on release: a platformer cannot wait for the finger to lift. */
@Composable
private fun ActionButton(
    label: String, size: Dp, modifier: Modifier, onPress: () -> Unit, glyph: DrawScope.() -> Unit,
) {
    var held by remember { mutableStateOf(false) }
    Canvas(
        modifier.size(size).clip(CircleShape)
            .semantics { contentDescription = label; onClick { onPress(); true } }
            .pointerInput(onPress) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    held = true
                    onPress()
                    try {
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            change.consume()
                            if (!change.pressed) break
                        }
                    } finally {
                        held = false
                    }
                }
            },
    ) {
        drawCircle(if (held) Palette.Coral else Palette.Deep, alpha = if (held) 0.85f else 0.5f)
        drawCircle(Palette.Sand, this.size.minDimension / 2 - 1.5.dp.toPx(), alpha = 0.85f, style = Stroke(2.dp.toPx()))
        glyph()
    }
}

private fun DrawScope.line(points: List<Pair<Float, Float>>) {
    val path = Path()
    points.forEachIndexed { i, (x, y) ->
        if (i == 0) path.moveTo(x * size.width, y * size.height) else path.lineTo(x * size.width, y * size.height)
    }
    drawPath(path, Palette.Sand, style = Stroke(size.width * 0.06f, cap = StrokeCap.Round))
}

private fun DrawScope.jumpGlyph() {
    line(listOf(0.32f to 0.46f, 0.5f to 0.28f, 0.68f to 0.46f))
    line(listOf(0.5f to 0.3f, 0.5f to 0.7f))
}

private fun DrawScope.hookGlyph() {
    line(listOf(0.3f to 0.72f, 0.62f to 0.36f))
    line(listOf(0.54f to 0.28f, 0.7f to 0.28f, 0.72f to 0.46f, 0.62f to 0.5f))
}

private fun DrawScope.dodgeGlyph() {
    line(listOf(0.28f to 0.34f, 0.44f to 0.5f, 0.28f to 0.66f))
    line(listOf(0.52f to 0.34f, 0.68f to 0.5f, 0.52f to 0.66f))
}

private val STICK_REACH = 58.dp
