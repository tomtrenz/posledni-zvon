package game.lastbell.sim

import game.lastbell.core.EnemyKind
import game.lastbell.core.EnemySpawn
import game.lastbell.core.GameEvent
import game.lastbell.core.GameInput
import game.lastbell.core.Phase
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.PI

class EnemyTest {
    private val facingPlayer = PI.toFloat()

    private fun fight(kind: EnemyKind, vararg at: Vec3) = Player(
        stage(floor()).copy(enemies = at.mapIndexed { i, p -> EnemySpawn(i + 1, kind, p, facingPlayer) }),
    )

    private fun Player.foe(id: Int = 1) = state.enemies.single { it.id == id }
    private fun Player.swing() { frame(NOTHING.copy(attack = true)); hold(NOTHING, 0.45f) }

    @Test
    fun `telegraphs for about half a second, then hits`() {
        val p = fight(EnemyKind.DIVER, Vec3(0f, 0f, -4f))
        p.until { it.foe().windup > 0f }
        assertEquals(4, p.me.health)
        var last = 0f
        val took = p.until {
            val w = it.foe().windup
            assertTrue(w >= last || w == 0f)
            last = w
            it.me.health == 3
        }
        assertEquals(0.55f, took, 0.05f)
        assertEquals(Pose.ATTACK, p.foe().pose)
        assertEquals(Pose.HURT, p.me.pose)
        assertTrue(p.events.any { it is GameEvent.Hit && it.onPlayer })
    }

    @Test
    fun `a dodge during the telegraph avoids the strike`() {
        for (side in listOf(GameInput(moveX = 1f), GameInput(moveX = -1f), BACK, FORWARD)) {
            val p = fight(EnemyKind.DIVER, Vec3(0f, 0f, -4f))
            p.until { it.foe().windup > 0.75f }
            p.frame(side.copy(dodge = true))
            p.hold(NOTHING, 0.35f)
            assertEquals(4, p.me.health, "dodge $side")
        }
    }

    @Test
    fun `stays calm far away and never leaves its platform`() {
        val level = stage(slab(1, -3f..3f, -3f..3f, 0f), slab(2, -3f..3f, -12f..-6f, 0f)).copy(
            enemies = listOf(EnemySpawn(1, EnemyKind.DIVER, Vec3(0f, 0f, -9f), 0f)),
        )
        val p = Player(level)
        p.hold(NOTHING, 1f)
        assertEquals(-9f, p.foe().position.z, 0.01f)
        p.until(FORWARD) { it.at.z < -2f }
        p.hold(NOTHING, 5f)
        assertTrue(p.foe().position.z in -6.8f..-6.2f, "waits at the rim, is at ${p.foe().position}")
        assertEquals(0f, p.foe().position.y, 1e-3f)
        assertEquals(4, p.me.health)
    }

    @Test
    fun `a diver falls after three hits`() {
        val p = fight(EnemyKind.DIVER, Vec3(0f, 0f, -2f))
        repeat(3) { p.swing() }
        assertEquals(0, p.foe().health)
        assertEquals(Pose.DEAD, p.foe().pose)
        assertEquals(1, p.count<GameEvent.EnemyDown>())
        assertEquals(3, p.count<GameEvent.Hit>())
    }

    @Test
    fun `the swing lands after 0_16 s and turns to a target at the side`() {
        val p = Player(
            stage(floor()).copy(enemies = listOf(EnemySpawn(1, EnemyKind.DIVER, Vec3(-1.3f, 0f, -0.9f), 0f))),
            frame = 1f / 120f,
        )
        p.frame(NOTHING.copy(attack = true))
        val took = p.until(limit = 0.5f) { it.foe().health == 2 }
        assertEquals(0.16f, took, 0.02f)
    }

    @Test
    fun `a swing out of reach misses`() {
        val p = fight(EnemyKind.DIVER, Vec3(0f, 0f, 3.4f))
        p.frame(NOTHING.copy(attack = true))
        p.hold(NOTHING, 0.18f)
        assertEquals(3, p.foe().health)
    }

    @Test
    fun `a hit interrupts a diver but not the harbourmaster`() {
        fun hitDuringWindup(kind: EnemyKind): Player {
            val p = fight(kind, Vec3(0f, 0f, -3.5f))
            p.until { it.foe().windup > 0.1f }
            p.frame(NOTHING.copy(attack = true))
            p.until(limit = 0.3f) { it.foe().health < kind.health }
            return p
        }
        val diver = hitDuringWindup(EnemyKind.DIVER)
        assertEquals(0f, diver.foe().windup)
        assertEquals(Pose.HURT, diver.foe().pose)
        diver.hold(NOTHING, 0.4f)
        assertEquals(4, diver.me.health)

        val master = hitDuringWindup(EnemyKind.HARBOURMASTER)
        assertTrue(master.foe().windup > 0f)
        master.until(limit = 0.6f) { it.me.health == 3 }
    }

    @Test
    fun `mashing attack does not beat the harbourmaster unharmed`() {
        val p = fight(EnemyKind.HARBOURMASTER, Vec3(0f, 0f, -3f))
        repeat(1200) { i ->
            val to = p.foe().position - p.at
            val d = to.normalized()
            if (p.state.phase == Phase.PLAYING) p.frame(GameInput(moveX = d.x, moveY = -d.z, attack = i % 5 == 0))
        }
        assertTrue(p.me.health <= 2, "player health ${p.me.health}")
    }

    @Test
    fun `two enemies never strike in the same instant`() {
        val p = fight(EnemyKind.DIVER, Vec3(-2f, 0f, -2f), Vec3(2f, 0f, -2f), Vec3(0f, 0f, 3f))
        val strikes = ArrayList<Float>()
        var before = p.state.enemies
        repeat(60 * 20) {
            if (p.state.phase != Phase.PLAYING) p.sim.respawn()
            before = p.state.enemies
            p.frame(NOTHING)
            p.state.enemies.zip(before).forEach { (now, old) ->
                if (now.pose == Pose.ATTACK && old.pose != Pose.ATTACK) strikes += p.state.time
            }
        }
        assertTrue(strikes.size >= 5)
        strikes.zipWithNext().forEach { (a, b) -> assertTrue(b - a > 0.4f, "strikes at $strikes") }
    }

    @Test
    fun `respawn keeps the defeated and restores the living`() {
        val p = fight(EnemyKind.DIVER, Vec3(0f, 0f, -2f), Vec3(0f, 0f, 7f))
        repeat(3) { p.swing() }
        assertEquals(0, p.foe(1).health)
        p.until(limit = 60f) { it.state.phase == Phase.DROWNED }
        p.sim.respawn()
        assertEquals(0, p.foe(1).health)
        assertEquals(3, p.foe(2).health)
        assertEquals(Vec3(0f, 0f, 7f), p.foe(2).position)
        p.sim.restart()
        assertEquals(3, p.foe(1).health)
    }
}
