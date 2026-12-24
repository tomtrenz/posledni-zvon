package game.lastbell.sim

import game.lastbell.core.Checkpoint
import game.lastbell.core.EnemyKind
import game.lastbell.core.EnemySpawn
import game.lastbell.core.GameEvent
import game.lastbell.core.GameInput
import game.lastbell.core.Hazard
import game.lastbell.core.LevelSpec
import game.lastbell.core.Mover
import game.lastbell.core.Phase
import game.lastbell.core.Pose
import game.lastbell.core.Tide
import game.lastbell.core.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.abs
import kotlin.math.sin

class WorldTest {
    // --- Collapsing solids ---------------------------------------------------------------------

    @Test
    fun `plank shakes, falls and returns after four seconds`() {
        val p = Player(stage(slab(7, -1f..1f, -1f..1f, 0f, 0.25f, collapseAfter = 0.9f), slab(2, -9f..9f, -9f..9f, -3f)))
        assertEquals(true, p.state.solids.single().shaking)
        assertTrue(p.state.solids.single().present)
        p.until { it.airborne }
        assertEquals(0.9f, p.state.time, 0.06f)
        p.until { !it.state.solids.single().present }
        val fell = 0.9f
        p.until { it.state.solids.isEmpty() }
        assertEquals(fell + 4f, p.state.time, 0.1f)
        assertEquals(-3f, p.at.y, 1e-3f)
    }

    @Test
    fun `plank cracks once per fall`() {
        val sim = LastBellSim(stage(slab(7, -1f..1f, -1f..1f, 0f, collapseAfter = 0.9f), slab(2, -9f..9f, -9f..9f, -3f)))
        val cracks = (1..120).flatMap { sim.step(FRAME, NOTHING) }.filterIsInstance<GameEvent.PlankCracked>()
        assertEquals(listOf(GameEvent.PlankCracked(7)), cracks)
    }

    // --- Hazards -------------------------------------------------------------------------------

    private fun hazardous(hazard: Hazard) = Player(stage(floor()).copy(hazards = listOf(hazard)))

    @Test
    fun `anchor hits, pushes and publishes its angle`() {
        val anchor = Hazard.SwingingAnchor(5, Vec3(0f, 5f, 0f), 4f, 0f, 0.6f, 2.8f, 0.25f)
        val p = hazardous(anchor)
        assertTrue(abs(p.state.hazards.single().value) <= 0.6f)
        p.until { it.me.health == 3 }
        assertEquals(Pose.HURT, p.me.pose)
        assertEquals(1, p.count<GameEvent.Hit>())
        p.hold(NOTHING, 0.3f)
        assertTrue(p.at.horizontal.length > 0.5f)
        // The published angle leads to the same place as the documented formula.
        val angle = p.state.hazards.single().value
        assertEquals(-sin(angle) * 4f, Motion.anchorPosition(anchor, angle).z, 1e-4f)
    }

    @Test
    fun `steam hurts only while it is on`() {
        val p = hazardous(Hazard.SteamVent(5, Vec3.ZERO, 2.6f, onSeconds = 1f, offSeconds = 2f, phase = 0.4f))
        assertEquals(0f, p.state.hazards.single().value)
        p.until { it.state.hazards.single().value == 1f }
        assertEquals(4, p.me.health)
        p.until(limit = 0.5f) { it.me.health == 3 }
        assertTrue(p.at.horizontal.length < 0.5f)
    }

    @Test
    fun `steam does not reach above its height`() {
        val level = stage(slab(1, -2f..2f, -2f..2f, 3f)).copy(
            spawn = Vec3(0f, 3f, 0f), hazards = listOf(Hazard.SteamVent(5, Vec3.ZERO, 2.6f, 2f, 0.5f)),
        )
        val p = Player(level)
        p.hold(NOTHING, 3f)
        assertEquals(4, p.me.health)
    }

    @Test
    fun `capstan bar hits a standing player but can be jumped`() {
        val capstan = Hazard.Capstan(5, Vec3(2f, 0f, 0f), 3f, 1.5f)
        val still = hazardous(capstan)
        still.hold(NOTHING, 3f)
        assertTrue(still.me.health < 4)

        val hopper = hazardous(capstan)
        repeat(60 * 12) {
            val feet = hopper.at
            val soon = Motion.touches(capstan, hopper.state.time + 0.22, feet, 0.1f)
            hopper.frame(NOTHING.copy(jump = soon && !hopper.airborne))
        }
        assertEquals(4, hopper.me.health)
        assertTrue(hopper.count<GameEvent.Jumped>() >= 5)
    }

    @Test
    fun `one second of protection after a hit`() {
        val p = hazardous(Hazard.SteamVent(5, Vec3.ZERO, 2.6f, 100f, 1f))
        val hits = ArrayList<Float>()
        val pinned = p.sim
        repeat(240) {
            // Walks back into the steam as fast as it can.
            val d = pinned.state.player.position
            val events = pinned.step(FRAME, GameInput(moveX = -d.x, moveY = d.z))
            if (events.any { it is GameEvent.Hit }) hits += pinned.state.time
        }
        assertTrue(hits.size >= 2)
        hits.zipWithNext().forEach { (a, b) -> assertTrue(b - a >= 0.98f, "$hits") }
    }

    @Test
    fun `dodge rolls through an anchor`() {
        val anchor = Hazard.SwingingAnchor(5, Vec3(0f, 5f, -1.6f), 4f, 1.57f, 0.01f, 3f)
        val run = hazardous(anchor)
        run.hold(FORWARD, 0.6f)
        assertEquals(3, run.me.health)
        val roll = hazardous(anchor)
        roll.frame(FORWARD.copy(dodge = true))
        roll.hold(FORWARD, 0.6f)
        assertEquals(4, roll.me.health)
        assertTrue(roll.at.z < -3f)
    }

    // --- Tide, respawn, pickups ----------------------------------------------------------------

    @Test
    fun `tide hurries when far below and holds back when close`() {
        fun rise(startY: Float): Float {
            val p = Player(stage(floor()).copy(tide = Tide(startY)))
            val from = p.state.waterY
            p.hold(NOTHING, 1f)
            return p.state.waterY - from
        }
        assertEquals(0.07f, rise(-3f), 0.005f)
        assertEquals(0.6f, rise(-30f), 0.01f)
        assertTrue(rise(-10f) in 0.08f..0.4f)
    }

    @Test
    fun `drowns once the feet are 0_6 m under`() {
        val p = Player(stage(floor()).copy(tide = Tide(-0.5f, 1f, 1f)))
        p.until { it.state.phase == Phase.DROWNED }
        assertEquals(0.6f, p.state.waterY, 0.03f)
        assertEquals(Pose.DEAD, p.me.pose)
        assertEquals(1, p.count<GameEvent.Drowned>())
        p.hold(FORWARD, 1f)
        assertEquals(1, p.count<GameEvent.Drowned>())
    }

    @Test
    fun `a fall of nine metres is fatal, a smaller one is not`() {
        fun fall(depth: Float): Phase {
            val p = Player(stage(slab(1, -1f..1f, -1f..1f, 0f), slab(2, -9f..9f, -9f..9f, -depth)))
            p.hold(FORWARD, 2.5f)
            return p.state.phase
        }
        assertEquals(Phase.PLAYING, fall(8.5f))
        assertEquals(Phase.DROWNED, fall(9.5f))
    }

    private val journey = stage(floor()).copy(
        checkpoints = listOf(Checkpoint(11, Vec3(0f, 0f, -6f), 1f), Checkpoint(12, Vec3(0f, 0f, -12f), 2f)),
        letters = listOf(Vec3(0f, 0.9f, -4f), Vec3(1.4f, 0.9f, -4f), Vec3(0f, 0.9f, -9f)),
    )

    @Test
    fun `checkpoints light in order and letters are collected within reach`() {
        val p = Player(journey)
        p.until(FORWARD) { it.at.z < -10.5f }
        assertEquals(listOf(GameEvent.CheckpointLit(11), GameEvent.CheckpointLit(12)), p.events.filterIsInstance<GameEvent.CheckpointLit>())
        assertEquals(setOf(0, 2), p.state.collectedLetters)
        p.until(BACK) { it.at.z > -5f }
        assertEquals(12, p.state.checkpointId, "running back must not lose progress")
    }

    @Test
    fun `respawn uses the lantern, heals, lowers the water and keeps letters`() {
        val p = Player(journey.copy(tide = Tide(-1f, 0.5f, 0.5f)))
        p.until(FORWARD) { it.state.checkpointId == 11 }
        p.until { it.state.phase == Phase.DROWNED }
        p.sim.respawn()
        assertEquals(Phase.PLAYING, p.state.phase)
        assertEquals(Vec3(0f, 0f, -6f), p.at)
        assertEquals(1f, p.me.yaw, 1e-4f)
        assertEquals(4, p.me.health)
        assertEquals(-6f, p.state.waterY, 1e-3f)
        assertEquals(setOf(0), p.state.collectedLetters)
        p.sim.restart()
        assertEquals(LastBellSim(journey.copy(tide = Tide(-1f, 0.5f, 0.5f))).state, p.state)
    }

    // --- The bell ------------------------------------------------------------------------------

    @Test
    fun `the bell rings only when the guard is down and only up close`() {
        val open = stage(floor(), goal = Vec3(0f, 0.25f, -6f))
        val swing = NOTHING.copy(attack = true)

        val far = Player(open)
        far.frame(swing); far.hold(NOTHING, 0.5f)
        assertEquals(Phase.PLAYING, far.state.phase)

        val near = Player(open)
        near.until(FORWARD) { it.at.z < -4f }
        near.frame(swing); near.hold(NOTHING, 0.5f)
        assertEquals(Phase.WON, near.state.phase)
        assertEquals(1, near.count<GameEvent.BellRung>())

        val guard = EnemySpawn(3, EnemyKind.HARBOURMASTER, Vec3(0f, 0f, 18f), 0f)
        val guarded = Player(open.copy(enemies = listOf(guard)))
        guarded.until(FORWARD) { it.at.z < -4f }
        guarded.frame(swing); guarded.hold(NOTHING, 0.5f)
        assertEquals(Phase.PLAYING, guarded.state.phase)
    }

    // --- Time ----------------------------------------------------------------------------------

    private val busy: LevelSpec = journey.copy(
        movers = listOf(Mover(slab(9, 2f..4f, -4f..-2f, 0.2f, 0.4f), Vec3(0f, 2f, 1f), 5f)),
        hazards = listOf(Hazard.Capstan(5, Vec3(0f, 0f, -8f), 2f, 1.4f)),
        enemies = listOf(EnemySpawn(3, EnemyKind.DIVER, Vec3(2f, 0f, -5f), 0f)),
    )

    private fun script(i: Int) = GameInput(
        moveX = sin(i * 0.05f), moveY = 0.6f, cameraYaw = i * 0.01f,
        jump = i % 47 == 0, attack = i % 31 == 0, dodge = i % 113 == 0,
    )

    @Test
    fun `same inputs give the same states`() {
        val a = LastBellSim(busy)
        val b = LastBellSim(busy)
        repeat(1500) { i ->
            val dt = if (i % 3 == 0) 0.011f else 0.019f
            assertEquals(a.step(dt, script(i)), b.step(dt, script(i)))
            assertEquals(a.state, b.state)
        }
        a.restart()
        val fresh = LastBellSim(busy)
        repeat(300) { i -> assertEquals(fresh.step(FRAME, script(i)), a.step(FRAME, script(i))) }
        assertEquals(fresh.state, a.state)
    }

    @Test
    fun `a press on a very short frame is neither lost nor doubled`() {
        val sim = LastBellSim(stage(floor()))
        repeat(20) { sim.step(FRAME, NOTHING) }
        val events = ArrayList<GameEvent>()
        events += sim.step(0.002f, NOTHING.copy(jump = true))
        assertTrue(events.isEmpty())
        repeat(200) { events += sim.step(0.002f, NOTHING) }
        assertEquals(1, events.count { it is GameEvent.Jumped })

        sim.restart()
        repeat(20) { sim.step(FRAME, NOTHING) }
        val long = sim.step(0.2f, NOTHING.copy(attack = true))
        assertEquals(1, long.count { it is GameEvent.Swung })
    }

    @Test
    fun `zero and huge frames are harmless`() {
        val sim = LastBellSim(busy)
        val before = sim.state
        assertTrue(sim.step(0f, NOTHING).isEmpty())
        assertEquals(before.player, sim.state.player)
        sim.step(100f, FORWARD)
        assertTrue(sim.state.time < 0.3f)
        sim.step(Float.NaN, FORWARD)
        assertFalse(sim.state.player.position.x.isNaN())
    }

    @Test
    fun `solids in place are not listed`() {
        assertTrue(Player(stage(floor())).state.solids.isEmpty())
        assertNull(Player(stage(floor())).state.checkpointId)
    }
}
