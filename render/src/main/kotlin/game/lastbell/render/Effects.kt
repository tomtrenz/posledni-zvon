package game.lastbell.render

import game.lastbell.core.EnemyKind
import game.lastbell.core.GameEvent
import game.lastbell.core.Hazard
import game.lastbell.core.LevelSpec
import game.lastbell.core.Surface
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/** Turns events and hazards into particles and camera shake. Holds no Filament object. */
internal class Effects(private val level: LevelSpec, quality: RenderQuality, private val rig: CameraRig) {
    val pool = ParticlePool(quality.particles)
    private val seed = pool.seed
    private val budget = quality.particles / 288f

    /** Bell wave on the water: centre, radius, strength. */
    var bellRadius = 0f
        private set
    var bellStrength = 0f
        private set
    /** Seconds since the bell was struck, or negative. */
    var sinceBell = -1f
        private set

    private var steamDue = 0f
    private var sprayDue = 0f
    private var lampDue = 0f
    private var glintDue = 0f

    fun reset() {
        pool.clear()
        sinceBell = -1f
        bellStrength = 0f
    }

    fun onEvent(e: GameEvent, state: WorldState) {
        when (e) {
            is GameEvent.Step -> step(e.at, e.surface)
            is GameEvent.Landed -> landed(e.at, e.speed)
            is GameEvent.Hit -> hit(e.at, e.onPlayer)
            is GameEvent.EnemyDown -> enemyDown(e)
            is GameEvent.CheckpointLit -> level.checkpoints.firstOrNull { it.id == e.id }?.let { lit(it.position) }
            is GameEvent.LetterFound -> level.letters.getOrNull(e.index)?.let(::letterFound)
            is GameEvent.PlankCracked -> plank(e.solidId)
            GameEvent.Jumped -> puffs(state.player.position, 4, 0.7f, 0.16f, Palette.stoneTop)
            GameEvent.Swung -> Unit
            GameEvent.Drowned -> splash(state.player.position, state.waterY)
            GameEvent.BellRung -> bell()
        }
    }

    fun update(state: WorldState, dt: Float) {
        if (dt > 0f) {
            steam(state, dt)
            spray(state, dt)
            glints(state, dt)
        }
        if (sinceBell >= 0f) {
            sinceBell += dt
            bellRadius = 4f + sinceBell * 17f
            bellStrength = max(0f, 1f - sinceBell / 7f)
        }
        pool.step(dt, state.waterY)
    }

    // --- One-off bursts -------------------------------------------------------------------------

    private fun many(n: Int) = max(1, (n * budget).toInt())

    private fun dustOf(surface: Surface) = when (surface) {
        Surface.STONE, Surface.PLASTER -> Palette.stoneTop
        Surface.WOOD -> Palette.woodTop
        Surface.COPPER -> Palette.verdigris
    }

    private fun step(at: Vec3, surface: Surface) = puffs(at, 2, 0.35f, 0.09f, dustOf(surface))

    private fun puffs(at: Vec3, count: Int, speed: Float, size: Float, color: Rgb) {
        for (i in 0 until many(count)) {
            val a = pool.random() * TAU
            seed.reset(ParticleShape.PUFF, at.x + cos(a) * 0.12f, at.y + 0.06f, at.z + sin(a) * 0.12f)
            seed.vx = cos(a) * speed * (0.5f + pool.random()); seed.vz = sin(a) * speed * (0.5f + pool.random())
            seed.vy = 0.25f + 0.35f * pool.random()
            seed.life = 0.45f + 0.35f * pool.random()
            seed.size = size; seed.grow = size * 2.6f
            seed.drag = 3f; seed.spin = pool.signed()
            seed.color(color, 0.55f); seed.opacity = 0.34f
            pool.spawn()
        }
    }

    private fun landed(at: Vec3, speed: Float) {
        val hard = clamp01((speed - 5f) / 12f)
        puffs(at, 5 + (10 * hard).toInt(), 1.2f + 1.8f * hard, 0.12f + 0.08f * hard, Palette.stoneTop)
        rig.shake(0.10f + 0.40f * hard)
    }

    private fun hit(at: Vec3, onPlayer: Boolean) {
        rig.shake(if (onPlayer) 0.62f else 0.30f)
        seed.reset(ParticleShape.STAR, at.x, at.y, at.z)
        seed.life = 0.16f; seed.size = if (onPlayer) 0.55f else 0.45f; seed.grow = 2f; seed.spin = 1f
        seed.color(if (onPlayer) Palette.coral else Palette.lamp, 3f); seed.cover = 0f
        pool.spawn()
        sparks(at, if (onPlayer) 8 else 16, if (onPlayer) Palette.coral else Palette.lamp, 6.5f)
    }

    private fun sparks(at: Vec3, count: Int, color: Rgb, speed: Float) {
        for (i in 0 until many(count)) {
            val a = pool.random() * TAU
            val up = pool.random() * 1.1f - 0.15f
            val v = speed * (0.35f + 0.65f * pool.random())
            seed.reset(ParticleShape.SPARK, at.x, at.y, at.z)
            seed.vx = cos(a) * v; seed.vz = sin(a) * v; seed.vy = up * v
            seed.life = 0.25f + 0.35f * pool.random()
            seed.size = 0.030f + 0.025f * pool.random(); seed.gravity = 12f; seed.drag = 1.5f
            seed.color(color, 5f); seed.cover = 0f
            pool.spawn()
        }
    }

    private fun enemyDown(e: GameEvent.EnemyDown) {
        val big = level.enemies.firstOrNull { it.id == e.id }?.kind == EnemyKind.HARBOURMASTER
        val size = if (big) 1.5f else 1f
        val at = Vec3(e.at.x, e.at.y + 1.0f * size, e.at.z)
        rig.shake(0.35f * size)
        sparks(at, (26 * size).toInt(), Palette.lamp, 7f * size)
        for (i in 0 until many((14 * size).toInt())) steamPuff(at.x, at.y, at.z, 1.6f, 1.6f + pool.random() * 1.5f, 0.24f * size, 1.1f)
        for (i in 0 until many(9)) {
            seed.reset(ParticleShape.SPLINTER, at.x, at.y, at.z)
            seed.vx = pool.signed() * 4f; seed.vz = pool.signed() * 4f; seed.vy = 2f + pool.random() * 4f
            seed.life = 1.1f; seed.size = 0.08f * size; seed.gravity = 14f; seed.spin = 9f * pool.signed()
            seed.color(Palette.brass, 0.7f)
            pool.spawn()
        }
    }

    private fun lit(at: Vec3) {
        for (i in 0 until many(18)) {
            val a = TAU * i / 18f
            seed.reset(ParticleShape.SPARK, at.x + cos(a) * 0.7f, at.y + 0.2f + pool.random() * 0.4f, at.z + sin(a) * 0.7f)
            seed.vy = 1.0f + pool.random() * 1.2f
            seed.vx = -sin(a) * 0.9f; seed.vz = cos(a) * 0.9f
            seed.life = 0.9f + 0.6f * pool.random(); seed.size = 0.030f; seed.drag = 0.8f; seed.spin = 0.01f
            seed.color(Palette.lamp, 3.5f); seed.cover = 0f
            pool.spawn()
        }
        ring(at.x, at.y + 0.06f, at.z, 0.3f, 3.2f, 0.8f, Palette.lamp, 1.4f, 0f)
    }

    private fun letterFound(at: Vec3) {
        ring(at.x, at.y, at.z, 0.1f, 2.4f, 0.55f, Palette.paper, 1.6f, 0f)
        for (i in 0 until many(16)) {
            val a = pool.random() * TAU
            val v = 0.8f + 1.6f * pool.random()
            seed.reset(ParticleShape.STAR, at.x, at.y, at.z)
            seed.vx = cos(a) * v; seed.vz = sin(a) * v; seed.vy = 0.6f + 1.8f * pool.random()
            seed.life = 0.6f + 0.6f * pool.random(); seed.size = 0.06f + 0.05f * pool.random()
            seed.gravity = 1.8f; seed.drag = 1.6f; seed.spin = 2f * pool.signed()
            seed.color(if (i % 3 == 0) Palette.coral else Palette.lamp, 2.6f); seed.cover = 0f
            pool.spawn()
        }
    }

    private fun plank(id: Int) {
        val b = level.solids.firstOrNull { it.id == id }?.box ?: return
        for (i in 0 until many(16)) {
            val x = b.center.x + pool.signed() * b.half.x
            val z = b.center.z + pool.signed() * b.half.z
            seed.reset(ParticleShape.SPLINTER, x, b.center.y - b.half.y, z)
            seed.vx = pool.signed() * 1.4f; seed.vz = pool.signed() * 1.4f; seed.vy = pool.random() * 1.6f - 0.6f
            seed.life = 0.9f + 0.5f * pool.random(); seed.size = 0.07f + 0.09f * pool.random()
            seed.gravity = 11f; seed.spin = 8f * pool.signed()
            seed.color(Palette.woodTop, 0.6f)
            pool.spawn()
        }
        puffs(Vec3(b.center.x, b.center.y - b.half.y, b.center.z), 6, 1.2f, 0.18f, Palette.woodTop)
        rig.shake(0.16f)
    }

    private fun splash(at: Vec3, waterY: Float) {
        for (i in 0 until many(40)) {
            val a = pool.random() * TAU
            val v = 1f + 2.4f * pool.random()
            drop(at.x + cos(a) * 0.3f, waterY + 0.05f, at.z + sin(a) * 0.3f, cos(a) * v, 3f + 4f * pool.random(), sin(a) * v)
        }
        for (i in 0..2) ring(at.x, waterY + 0.12f, at.z, 0.3f, 2.6f, 1.6f, Palette.foam, 0.6f, i * 0.28f)
    }

    /** Three rings race outwards from the bell and light falls from it like dust. */
    private fun bell() {
        sinceBell = 0f
        rig.shake(0.9f)
        val g = level.goal
        for (i in 0..4) {
            ring(g.x, g.y + 2.9f, g.z, 0.8f, 13f, 2.6f, if (i % 2 == 0) Palette.lamp else Palette.coral, 1.7f, i * 0.55f)
        }
        for (i in 0 until many(70)) {
            val a = pool.random() * TAU
            val r = 0.4f + 1.1f * pool.random()
            seed.reset(ParticleShape.SPARK, g.x + cos(a) * r, g.y + 2.9f + 1.4f * pool.random(), g.z + sin(a) * r)
            seed.vx = cos(a) * 2.2f * pool.random(); seed.vz = sin(a) * 2.2f * pool.random(); seed.vy = 0.8f * pool.signed()
            seed.life = 1.8f + 2.2f * pool.random(); seed.size = 0.035f; seed.gravity = 0.55f; seed.drag = 0.7f; seed.spin = 0.01f
            seed.delay = 1.6f * pool.random()
            seed.color(Palette.lamp, 4f); seed.cover = 0f
            pool.spawn()
        }
    }

    private fun ring(x: Float, y: Float, z: Float, size: Float, grow: Float, life: Float, c: Rgb, strength: Float, delay: Float) {
        seed.reset(ParticleShape.RING, x, y, z)
        seed.size = size; seed.grow = grow; seed.life = life; seed.delay = delay
        seed.color(c, strength); seed.cover = 0f
        pool.spawn()
    }

    // --- Things that go on all the time ---------------------------------------------------------

    private fun steamPuff(x: Float, y: Float, z: Float, spread: Float, up: Float, size: Float, life: Float) {
        seed.reset(ParticleShape.PUFF, x, y, z)
        seed.vx = pool.signed() * spread * 0.4f; seed.vz = pool.signed() * spread * 0.4f; seed.vy = up
        seed.life = life * (0.75f + 0.5f * pool.random()); seed.size = size; seed.grow = size * 0.9f
        seed.drag = 0.7f; seed.spin = pool.signed() * 1.5f
        seed.color(Palette.foam, 0.95f); seed.opacity = 0.42f
        pool.spawn()
    }

    private fun steam(state: WorldState, dt: Float) {
        steamDue += dt * 26f * budget
        val bursts = steamDue.toInt()
        if (bursts == 0) return
        steamDue -= bursts
        for (k in state.hazards.indices) {
            val h = state.hazards[k]
            val vent = level.hazards.getOrNull(k)?.takeIf { it.id == h.id } ?: continue
            if (vent !is Hazard.SteamVent || !near(vent.base, state.player.position, 24f)) continue
            val on = h.value > 0.5f
            if (!on && pool.random() > 0.10f) continue
            for (i in 0 until if (on) bursts * 2 else 1) {
                val a = pool.random() * TAU
                // Puffs swell as they rise: they start narrow so the column stays inside its radius.
                val size = 0.13f
                val r = (Hazard.STEAM_RADIUS - 0.42f) * sqrt(pool.random())
                val life = if (on) 0.62f else 0.8f
                steamPuff(
                    vent.base.x + cos(a) * r, vent.base.y + 0.05f, vent.base.z + sin(a) * r,
                    if (on) 0.25f else 0.1f, if (on) vent.height / (life * 0.82f) else 0.35f, if (on) size * 1.35f else size * 0.6f, life,
                )
            }
        }
    }

    private fun drop(x: Float, y: Float, z: Float, vx: Float, vy: Float, vz: Float) {
        seed.reset(ParticleShape.DROP, x, y, z)
        seed.vx = vx; seed.vy = vy; seed.vz = vz
        seed.life = 1.2f; seed.size = 0.025f + 0.035f * pool.random(); seed.gravity = 11f; seed.drag = 0.3f
        seed.color(Palette.foam, 0.8f); seed.opacity = 0.75f
        pool.spawn()
    }

    /** Waves breaking on the walls that stand in the water near the player. */
    private fun spray(state: WorldState, dt: Float) {
        sprayDue += dt * 9f * budget
        while (sprayDue >= 1f) {
            sprayDue -= 1f
            val p = state.player.position
            if (p.y - state.waterY > 16f) continue
            val s = level.solids[(pool.random() * level.solids.size).toInt().coerceAtMost(level.solids.size - 1)].box
            if (state.waterY < s.center.y - s.half.y || state.waterY > s.center.y + s.half.y) continue
            if (!near(s.center, p, 20f)) continue
            val alongX = pool.random() < 0.5f
            val side = if (pool.random() < 0.5f) -1f else 1f
            val x = s.center.x + if (alongX) pool.signed() * s.half.x else side * (s.half.x + 0.05f)
            val z = s.center.z + if (alongX) side * (s.half.z + 0.05f) else pool.signed() * s.half.z
            val ox = if (alongX) 0f else side
            val oz = if (alongX) side else 0f
            for (i in 0 until 5) drop(
                x, state.waterY + 0.1f, z,
                ox * (0.4f + pool.random()) + pool.signed() * 0.7f, 1.8f + 2.6f * pool.random(), oz * (0.4f + pool.random()) + pool.signed() * 0.7f,
            )
            seed.reset(ParticleShape.PUFF, x + ox * 0.2f, state.waterY + 0.25f, z + oz * 0.2f)
            seed.vy = 1.1f; seed.vx = ox * 0.4f; seed.vz = oz * 0.4f
            seed.life = 0.8f; seed.size = 0.25f; seed.grow = 0.7f; seed.gravity = 0.9f; seed.spin = 0.5f
            seed.color(Palette.foam, 0.75f); seed.opacity = 0.30f
            pool.spawn()
        }
    }

    /** Letters twinkle, the active lamp sheds a few sparks. */
    private fun glints(state: WorldState, dt: Float) {
        glintDue += dt
        if (glintDue > 0.55f) {
            glintDue = 0f
            for (i in level.letters.indices) {
                if (i in state.collectedLetters) continue
                val at = level.letters[i]
                if (!near(at, state.player.position, 26f) || pool.random() < 0.35f) continue
                seed.reset(ParticleShape.STAR, at.x + pool.signed() * 0.2f, at.y + pool.signed() * 0.14f, at.z + pool.signed() * 0.2f)
                seed.life = 0.5f; seed.size = 0.13f; seed.spin = 1.2f; seed.color(Palette.lamp, 2.4f); seed.cover = 0f
                pool.spawn()
            }
        }
        lampDue += dt
        val active = state.checkpointId ?: return
        if (lampDue < 0.4f) return
        lampDue = 0f
        for (i in level.checkpoints.indices) {
            val c = level.checkpoints[i]
            if (c.id != active || !near(c.position, state.player.position, 18f)) continue
            seed.reset(ParticleShape.SPARK, c.position.x + pool.signed(), c.position.y + 0.3f, c.position.z + pool.signed())
            seed.vy = 0.5f; seed.life = 1.6f; seed.size = 0.018f; seed.spin = 0.01f; seed.color(Palette.lamp, 2.5f); seed.cover = 0f
            pool.spawn()
        }
    }

    private fun near(a: Vec3, b: Vec3, range: Float): Boolean {
        val x = a.x - b.x
        val y = a.y - b.y
        val z = a.z - b.z
        return x * x + y * y + z * z < range * range
    }
}
