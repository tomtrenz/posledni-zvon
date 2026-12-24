package game.lastbell.audio

import game.lastbell.audio.dsp.CommandQueue
import game.lastbell.audio.dsp.ControlBus
import game.lastbell.audio.dsp.Ctl
import game.lastbell.audio.dsp.Mood
import game.lastbell.audio.dsp.Sfx
import game.lastbell.core.Aabb
import game.lastbell.core.ActorState
import game.lastbell.core.Checkpoint
import game.lastbell.core.EnemyKind
import game.lastbell.core.EnemySpawn
import game.lastbell.core.GameEvent
import game.lastbell.core.Hazard
import game.lastbell.core.HazardState
import game.lastbell.core.LevelSpec
import game.lastbell.core.Phase
import game.lastbell.core.Pose
import game.lastbell.core.Solid
import game.lastbell.core.Surface
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI
import kotlin.math.sin

class SceneDirectorTest {
    private val level = LevelSpec(
        id = "test", title = "Test", spawn = Vec3.ZERO, spawnYaw = 0f,
        solids = listOf(
            Solid(1, Aabb(Vec3(0f, -0.5f, 0f), Vec3(2f, 0.5f, 2f)), Surface.WOOD),
            Solid(2, Aabb(Vec3(8f, -0.5f, 0f), Vec3(2f, 0.5f, 2f)), Surface.COPPER),
        ),
        hazards = listOf(
            Hazard.SteamVent(10, Vec3(4f, 0f, 0f), 3f, 1f, 1f),
            Hazard.SwingingAnchor(11, Vec3(-4f, 5f, 0f), 4f, 0f, 1f, 3f),
        ),
        enemies = listOf(EnemySpawn(20, EnemyKind.HARBOURMASTER, Vec3(0f, 0f, -5f), 0f)),
        checkpoints = listOf(Checkpoint(1, Vec3.ZERO, 0f)),
        goal = Vec3(0f, 27f, 0f),
    )
    private val controls = ControlBus()
    private val commands = CommandQueue()
    private val director = SceneDirector(controls, commands).also {
        it.load(level)
        drain()
    }

    private fun drain(): List<Int> = buildList { while (commands.poll()) add(commands.id) }

    private fun state(
        time: Float = 0f, at: Vec3 = Vec3.ZERO, waterY: Float = -20f, phase: Phase = Phase.PLAYING,
        enemies: List<ActorState> = emptyList(), hazards: List<HazardState> = emptyList(),
    ) = WorldState(
        time, phase, ActorState(0, at, 0f, Pose.IDLE, 0f, 4), enemies, emptyList(), hazards, waterY,
        null, emptySet(),
    )

    private fun update(state: WorldState, vararg events: GameEvent, yaw: Float = Float.NaN) =
        director.update(state, events.toList(), yaw)

    @Test
    fun `steam is panned to its side and follows the listener`() {
        val on = state(hazards = listOf(HazardState(10, 1f)))
        update(on)
        val left = controls.get(Ctl.STEAM_L)
        val right = controls.get(Ctl.STEAM_R)
        assertTrue(right > left * 1.5f && left > 0f)
        update(on, yaw = PI.toFloat())
        assertEquals(right, controls.get(Ctl.STEAM_L), 1e-3f)
        update(state(hazards = listOf(HazardState(10, 0f))))
        assertEquals(0f, controls.get(Ctl.STEAM_R))
        update(state(at = Vec3(60f, 0f, 0f), hazards = listOf(HazardState(10, 1f))))
        assertEquals(0f, controls.get(Ctl.STEAM_R))
    }

    @Test
    fun `anchor creaks with its speed and gives its slot back`() {
        fun at(t: Float, player: Vec3 = Vec3.ZERO) =
            state(time = t, at = player, hazards = listOf(HazardState(11, sin(t * 2f * PI.toFloat() / 3f))))
        update(at(0f))
        update(at(0.02f))
        assertEquals(1f, controls.get(Ctl.CREAK_SPEED), 0.05f)
        assertTrue(controls.get(Ctl.CREAK_L) > controls.get(Ctl.CREAK_R))
        repeat(20) { update(at(0.02f)) }
        assertEquals(0f, controls.get(Ctl.CREAK_SPEED), "a frozen game must not creak")
        update(at(0.04f, Vec3(80f, 0f, 0f)))
        assertEquals(0f, controls.get(Ctl.CREAK_L))
        update(at(0.06f))
        assertTrue(controls.get(Ctl.CREAK_L) > 0f)
    }

    @Test
    fun `water and enemies raise the tension`() {
        update(state(waterY = -20f))
        assertEquals(0f, controls.get(Ctl.WATER))
        assertEquals(0f, controls.get(Ctl.THREAT))
        val boss = ActorState(20, Vec3(0f, 0f, -3f), 0f, Pose.IDLE, 0f, 8)
        update(state(waterY = -0.2f, enemies = listOf(boss)))
        assertEquals(1f, controls.get(Ctl.WATER))
        assertEquals(1f, controls.get(Ctl.THREAT))
        update(state(enemies = listOf(boss.copy(health = 0, pose = Pose.DEAD))))
        assertEquals(0f, controls.get(Ctl.THREAT))
    }

    private fun everyEvent(): List<Pair<GameEvent, Sfx>> {
        val at = Vec3.ZERO
        return listOf(
            GameEvent.Step(at, Surface.STONE) to Sfx.STEP_STONE,
            GameEvent.Step(at, Surface.WOOD) to Sfx.STEP_WOOD,
            GameEvent.Step(at, Surface.COPPER) to Sfx.STEP_COPPER,
            GameEvent.Step(at, Surface.PLASTER) to Sfx.STEP_PLASTER,
            GameEvent.Hit(at, true) to Sfx.HIT_PLAYER,
            GameEvent.Hit(at, false) to Sfx.HIT_BRASS,
            GameEvent.EnemyDown(20, at) to Sfx.ENEMY_DOWN,
            GameEvent.CheckpointLit(1) to Sfx.LANTERN,
            GameEvent.LetterFound(0) to Sfx.LETTER,
            GameEvent.PlankCracked(1) to Sfx.PLANK_CRACK,
            GameEvent.Jumped to Sfx.JUMP,
            GameEvent.Swung to Sfx.SWING,
            GameEvent.Drowned to Sfx.DROWN,
            GameEvent.BellRung to Sfx.BELL,
        )
    }

    @Test
    fun `every event makes a sound, with or without a level`() {
        val bare = SceneDirector(controls, commands)
        for ((event, sfx) in everyEvent()) {
            update(state(), event)
            assertEquals(listOf(sfx.ordinal), drain(), "$event")
            bare.update(state(hazards = listOf(HazardState(10, 1f))), listOf(event), Float.NaN)
            assertEquals(listOf(sfx.ordinal), drain(), "$event without a level")
        }
    }

    @Test
    fun `landing uses its speed and the floor below`() {
        update(state(), GameEvent.Landed(Vec3.ZERO, 5f))
        assertEquals(listOf(Sfx.LAND.ordinal, Sfx.STEP_WOOD.ordinal), drain())
        val copper = Vec3(8f, 0f, 0f)
        update(state(at = copper), GameEvent.Landed(copper, 14f))
        assertEquals(listOf(Sfx.LAND_HARD.ordinal, Sfx.STEP_COPPER.ordinal), drain())
    }

    @Test
    fun `restart after the win stops the bell`() {
        update(state(phase = Phase.WON), GameEvent.BellRung)
        assertEquals(Mood.WON.ordinal.toFloat(), controls.get(Ctl.MOOD))
        drain()
        update(state())
        assertEquals(listOf(CommandQueue.FADE_EFFECTS), drain())
    }

    @Test
    fun `windup warns once per strike and is dropped while silent`() {
        fun wound(windup: Float) =
            state(enemies = listOf(ActorState(20, Vec3(0f, 0f, -3f), 0f, Pose.IDLE, 0f, 8, windup)))
        update(wound(0f))
        assertEquals(emptyList<Int>(), drain())
        update(wound(0.1f))
        update(wound(0.6f))
        assertEquals(listOf(Sfx.WINDUP.ordinal), drain())
        update(wound(0f))
        director.update(wound(0.1f), emptyList(), Float.NaN, audible = false)
        update(wound(0.5f))
        assertEquals(emptyList<Int>(), drain())
    }
}
