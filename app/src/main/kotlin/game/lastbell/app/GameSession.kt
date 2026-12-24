package game.lastbell.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import game.lastbell.core.GameAudio
import game.lastbell.core.GameEvent
import game.lastbell.core.GameInput
import game.lastbell.core.GameRenderer
import game.lastbell.core.GameSim
import game.lastbell.core.Phase
import game.lastbell.core.WorldState
import game.lastbell.ui.Controls
import game.lastbell.ui.GameActions
import game.lastbell.ui.Record
import game.lastbell.ui.Screen

/** Ties simulation, picture, sound and UI together. Main thread only. */
internal class GameSession(
    private val sim: GameSim,
    private val renderer: GameRenderer,
    private val audio: GameAudio,
    private val records: RecordStore,
) : GameActions {
    val level = sim.level
    val controls = Controls().apply { reset(level.spawnYaw) }

    var world: WorldState by mutableStateOf(sim.state)
        private set
    var screen by mutableStateOf(Screen.TITLE)
        private set
    var best: Record? by mutableStateOf(records.best(level.id))
        private set

    private var lastFrame = 0L

    init {
        renderer.load(level)
        audio.load(level)
        audio.setPaused(true)
    }

    fun frame(nanos: Long) {
        // A long stall (app switch, first shader) must not turn into one giant step.
        val dt = if (lastFrame == 0L) 0f else ((nanos - lastFrame) / 1e9f).coerceIn(0f, 0.05f)
        lastFrame = nanos
        val events: List<GameEvent> = if (screen == Screen.PLAYING) {
            val input = controls.poll(dt)
            sim.step(dt, if (sim.state.phase == Phase.PLAYING) input else GameInput(cameraYaw = input.cameraYaw))
        } else {
            emptyList()
        }
        world = sim.state
        if (GameEvent.BellRung in events) {
            best = records.offer(level.id, Record(world.time, world.collectedLetters.size))
        }
        audio.update(world, events, controls.yaw)
        renderer.render(world, controls.camera, events, dt)
    }

    fun onBackground() {
        if (screen == Screen.PLAYING) pause()
        audio.setPaused(true)
        lastFrame = 0L
    }

    fun release() {
        audio.release()
        renderer.release()
    }

    override fun play() = resume()

    override fun pause() {
        screen = Screen.PAUSED
        controls.releaseAll()
        audio.setPaused(true)
    }

    override fun resume() {
        screen = Screen.PLAYING
        audio.setPaused(false)
    }

    override fun respawn() {
        sim.respawn()
        val yaw = level.checkpoints.firstOrNull { it.id == sim.state.checkpointId }?.yaw ?: level.spawnYaw
        begin(yaw)
    }

    override fun restart() {
        sim.restart()
        begin(level.spawnYaw)
    }

    private fun begin(yaw: Float) {
        world = sim.state
        controls.reset(yaw)
        resume()
    }
}
