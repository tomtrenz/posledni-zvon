package game.lastbell.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import game.lastbell.core.LevelSpec
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Mira's phone: the tower seen from the side the camera faces, so left on the map is left on
 * screen. [world] and [yaw] are read while drawing, which keeps frames free of recomposition.
 */
@Composable
internal fun PhoneMap(
    level: LevelSpec, world: () -> WorldState, yaw: () -> Float,
    open: Boolean, onToggle: () -> Unit, modifier: Modifier = Modifier,
) {
    val grow by animateFloatAsState(if (open) 1f else 0f, spring(0.78f, 380f), label = "phone")
    val bounds = remember(level) { MapBounds.of(level) }
    Canvas(
        modifier.width((62 + 108 * grow).dp).aspectRatio(0.52f)
            .semantics { contentDescription = "Telefon s mapou věže" }
            .clickable(remember { MutableInteractionSource() }, null, onClick = onToggle),
    ) {
        val corner = size.width * 0.13f
        drawRoundRect(Color(0xFF10181B), cornerRadius = CornerRadius(corner))
        drawRoundRect(Palette.Mustard, cornerRadius = CornerRadius(corner), style = Stroke(size.width * 0.03f))
        val edge = size.width * 0.07f
        drawCircle(Color(0xFF39474B), size.width * 0.02f, Offset(size.width / 2, edge * 0.9f))
        clipRect(edge, edge * 1.8f, size.width - edge, size.height - edge * 1.4f) {
            drawTower(level, world(), yaw(), bounds, edge)
        }
    }
}

internal data class MapBounds(val low: Float, val high: Float, val reach: Float) {
    companion object {
        fun of(level: LevelSpec) = MapBounds(
            low = level.tide.startY - 1f,
            high = maxOf(level.goal.y, level.solids.maxOf { it.box.top }) + 4f,
            reach = level.solids.maxOf { s ->
                maxOf(
                    s.box.center.horizontal.length + maxOf(s.box.half.x, s.box.half.z), 1f,
                )
            } + 1f,
        )
    }
}

private fun DrawScope.drawTower(level: LevelSpec, world: WorldState, yaw: Float, b: MapBounds, edge: Float) {
    val rx = cos(yaw)
    val rz = -sin(yaw)
    val facing = Vec3.fromYaw(yaw)
    val top = edge * 1.8f
    val height = size.height - edge * 3.2f
    val width = size.width - edge * 2
    fun px(p: Vec3) = edge + width * (0.5f + (p.x * rx + p.z * rz) / (2 * b.reach))
    fun py(y: Float) = top + height * (1f - (y - b.low) / (b.high - b.low))
    fun at(p: Vec3) = Offset(px(p), py(p.y))
    val dot = size.width * 0.034f

    drawRect(Color(0xFF17383D), Offset(edge, top), Size(width, height))
    // Far side first and dim, so the near half of the spiral reads on top.
    for (near in booleanArrayOf(false, true)) {
        for (solid in level.solids) {
            if ((solid.box.center.dot(facing) < 0f) != near) continue
            val half = (solid.box.half.x * kotlin.math.abs(rx) + solid.box.half.z * kotlin.math.abs(rz)) / (2 * b.reach) * width
            val y0 = py(solid.box.top)
            val y1 = py(solid.box.center.y - solid.box.half.y)
            val color = if (solid.collapseAfter != null) Palette.Coral else Palette.Ochre
            drawRect(color, Offset(px(solid.box.center) - half, y0), Size(half * 2, (y1 - y0).coerceAtLeast(1.5f)), if (near) 0.95f else 0.35f)
        }
        for (mover in level.movers) {
            val offset = world.solids.firstOrNull { it.id == mover.solid.id }?.offset ?: Vec3.ZERO
            drawCircle(Palette.Foam, dot * 0.8f, at(mover.solid.box.center + offset), 0.6f)
        }
    }

    val surface = py(world.waterY).coerceIn(top, top + height)
    val sea = Path().apply {
        moveTo(edge, top + height)
        for (i in 0..16) {
            val x = edge + width * i / 16f
            lineTo(x, surface + sin(i * 0.9f + world.time * 2.4f) * size.width * 0.008f)
        }
        lineTo(edge + width, top + height)
        close()
    }
    drawPath(sea, Palette.Sea, alpha = 0.78f)

    for (c in level.checkpoints) {
        val lit = world.checkpointId?.let { c.id <= it } ?: false
        drawCircle(Palette.Mustard, dot, at(c.position), style = if (lit) androidx.compose.ui.graphics.drawscope.Fill else Stroke(dot * 0.5f))
    }
    drawBell(at(level.goal), dot * 1.9f)

    val pulse = (sin(world.time * 2f * PI.toFloat() / 1.2f) + 1f) / 2f
    val mira = at(world.player.position + Vec3(0f, 0.9f, 0f))
    drawCircle(Palette.Sand, dot * (1.5f + pulse), mira, 0.35f)
    drawCircle(Palette.Sand, dot * 1.25f, mira)
}

private fun DrawScope.drawBell(at: Offset, r: Float) {
    val bell = Path().apply {
        moveTo(at.x - r, at.y + r * 0.7f)
        quadraticTo(at.x - r * 0.6f, at.y + r * 0.2f, at.x - r * 0.55f, at.y - r * 0.3f)
        quadraticTo(at.x, at.y - r * 1.4f, at.x + r * 0.55f, at.y - r * 0.3f)
        quadraticTo(at.x + r * 0.6f, at.y + r * 0.2f, at.x + r, at.y + r * 0.7f)
        close()
    }
    drawPath(bell, Palette.Mustard)
    drawCircle(Palette.Mustard, r * 0.24f, Offset(at.x, at.y + r * 0.9f))
}
