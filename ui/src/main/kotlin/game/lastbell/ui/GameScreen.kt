package game.lastbell.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import game.lastbell.core.LevelSpec
import game.lastbell.core.Phase
import game.lastbell.core.WorldState

enum class Screen { TITLE, PLAYING, PAUSED }

data class Record(val seconds: Float, val letters: Int)

interface GameActions {
    fun play()
    fun pause()
    fun resume()
    fun respawn()
    fun restart()
}

private const val MAX_HEALTH = 4

/** Everything drawn above the 3D view. [world] is a lambda so that reads stay local. */
@Composable
fun GameScreen(
    screen: Screen, level: LevelSpec, world: () -> WorldState,
    controls: Controls, best: Record?, actions: GameActions,
) {
    val phase by remember(level) { derivedStateOf { world().phase } }
    Box(Modifier.fillMaxSize()) {
        when {
            screen == Screen.TITLE -> TitlePanel(best, actions)
            phase == Phase.DROWNED -> Panel(
                "Příliv tě dostihl", "Lucerna u posledního zvonku ještě svítí.",
                "Zkusit znovu" to actions::respawn, "Od začátku" to actions::restart,
            )
            phase == Phase.WON -> {
                val end = remember { world() }
                Panel(
                    "Zvon zní nad mořem",
                    "Čas ${clock(end.time)}, dopisy ${end.collectedLetters.size} z ${level.letters.size}.",
                    "Hrát znovu" to actions::restart, null,
                )
            }
            screen == Screen.PAUSED -> Panel(
                "Pauza", "Voda počká. Ale jen teď.",
                "Pokračovat" to actions::resume, "Od začátku" to actions::restart,
            )
            else -> Playing(level, world, controls, actions)
        }
    }
}

@Composable
private fun BoxScope.Playing(level: LevelSpec, world: () -> WorldState, controls: Controls, actions: GameActions) {
    var phoneOpen by remember { mutableStateOf(false) }
    val health by remember(level) { derivedStateOf { world().player.health } }
    val letters by remember(level) { derivedStateOf { world().collectedLetters.size } }
    val margin by remember(level) { derivedStateOf { (world().player.position.y - world().waterY).toInt().coerceAtLeast(0) } }

    Box(Modifier.fillMaxSize().safeDrawingPadding()) {
        TouchLayer(controls)
        Row(Modifier.align(Alignment.TopStart).padding(16.dp), Arrangement.spacedBy(16.dp)) {
            PhoneMap(level, world, { controls.yaw }, phoneOpen, { phoneOpen = !phoneOpen })
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                HealthDrops(health)
                Text("Voda $margin m pod tebou", style = hudText(if (margin < 4) Palette.Coral else Palette.Sand))
                Text("Dopisy $letters z ${level.letters.size}", style = hudText(Palette.Sand))
            }
        }
        TextButton(actions::pause, Modifier.align(Alignment.TopEnd).padding(8.dp)) {
            Text("Pauza", style = hudText(Palette.Sand))
        }
    }
}

@Composable
private fun HealthDrops(health: Int) {
    Canvas(Modifier.size(116.dp, 28.dp).semantics { contentDescription = "Životy $health z $MAX_HEALTH" }) {
        val w = 22.dp.toPx()
        repeat(MAX_HEALTH) { i ->
            val x = i * (w + 6.dp.toPx()) + w / 2
            val flame = Path().apply {
                moveTo(x, 0f)
                quadraticTo(x + w * 0.75f, size.height * 0.6f, x, size.height)
                quadraticTo(x - w * 0.75f, size.height * 0.6f, x, 0f)
            }
            if (i < health) drawPath(flame, Palette.Mustard) else drawPath(flame, Palette.Deep, alpha = 0.45f)
            drawPath(flame, Palette.Sand, style = Stroke(1.5.dp.toPx()))
        }
    }
}

@Composable
private fun TitlePanel(best: Record?, actions: GameActions) {
    Column(
        Modifier.fillMaxSize()
            .background(Brush.horizontalGradient(listOf(Palette.Deep.copy(alpha = 0.92f), Color.Transparent)))
            .safeDrawingPadding().padding(start = 48.dp),
        Arrangement.Center,
    ) {
        Text("Poslední zvon", color = Palette.Sand, fontSize = 52.sp, fontWeight = FontWeight.Black)
        Text(
            "Slaník mizí pod hladinou. Vyšplhej na zvonici dřív než moře.",
            Modifier.widthIn(max = 380.dp).padding(top = 8.dp, bottom = 24.dp), color = Palette.Foam, fontSize = 18.sp,
        )
        MainButton("Hrát", actions::play)
        if (best != null) {
            Text(
                "Nejlepší výstup ${clock(best.seconds)}, dopisy ${best.letters}",
                Modifier.padding(top = 16.dp), color = Palette.Sand, fontSize = 16.sp,
            )
        }
    }
}

@Composable
private fun Panel(title: String, text: String, main: Pair<String, () -> Unit>, other: Pair<String, () -> Unit>?) {
    Column(
        Modifier.fillMaxSize().background(Palette.Deep.copy(alpha = 0.78f)).safeDrawingPadding(),
        Arrangement.Center, Alignment.CenterHorizontally,
    ) {
        Text(title, color = Palette.Sand, fontSize = 38.sp, fontWeight = FontWeight.Black)
        Text(text, Modifier.padding(top = 8.dp, bottom = 24.dp), color = Palette.Foam, fontSize = 18.sp)
        MainButton(main.first, main.second)
        if (other != null) {
            TextButton(other.second, Modifier.padding(top = 8.dp)) { Text(other.first, color = Palette.Sand, fontSize = 16.sp) }
        }
    }
}

@Composable
private fun MainButton(label: String, onClick: () -> Unit) {
    Button(
        onClick, shape = RoundedCornerShape(14.dp),
        colors = ButtonDefaults.buttonColors(Palette.Coral, Palette.Deep),
    ) { Text(label, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
}

private fun hudText(color: Color) = TextStyle(
    color = color, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
    shadow = Shadow(Palette.Deep, Offset(0f, 2f), 6f),
)

private fun clock(seconds: Float): String {
    val s = seconds.toInt()
    return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
}
