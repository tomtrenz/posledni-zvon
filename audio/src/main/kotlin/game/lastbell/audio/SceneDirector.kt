package game.lastbell.audio

import game.lastbell.audio.dsp.CommandQueue
import game.lastbell.audio.dsp.ControlBus
import game.lastbell.audio.dsp.Ctl
import game.lastbell.audio.dsp.Mood
import game.lastbell.audio.dsp.Sfx
import game.lastbell.audio.dsp.panLeft
import game.lastbell.audio.dsp.panRight
import game.lastbell.audio.dsp.smoothstep
import game.lastbell.core.EnemyKind
import game.lastbell.core.GameEvent
import game.lastbell.core.Hazard
import game.lastbell.core.LevelSpec
import game.lastbell.core.Phase
import game.lastbell.core.Pose
import game.lastbell.core.Surface
import game.lastbell.core.Vec3
import game.lastbell.core.WorldState
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Turns game states and events into sound controls. Runs on the game thread, holds no Android
 * types and works in plain floats so that a frame does not allocate. Until [load] is called it
 * knows no positions of hazards, so those are silent; everything else works.
 */
internal class SceneDirector(
    private val controls: ControlBus,
    private val commands: CommandQueue,
) {
    private var level = NO_LEVEL
    private var previousAngle = FloatArray(0)
    private var angularSpeed = FloatArray(0)
    private var stalledFrames = 0
    private var previousWindup = FloatArray(0)
    private val slotHazard = IntArray(Ctl.CREAK_SLOTS) { FREE }
    private var previousTime = Float.NaN
    private var previousPhase = Phase.PLAYING
    private var lastSurface = Surface.STONE

    // Listener for the current frame.
    private var earX = 0f
    private var earY = 0f
    private var earZ = 0f
    private var rightX = 1f
    private var rightZ = 0f

    // Results of locate().
    private var gain = 0f
    private var pan = 0f

    fun load(level: LevelSpec) {
        this.level = level
        previousAngle = FloatArray(level.hazards.size) { Float.NaN }
        angularSpeed = FloatArray(level.hazards.size)
        previousWindup = FloatArray(level.enemies.size)
        slotHazard.fill(FREE)
        previousTime = Float.NaN
        previousPhase = Phase.PLAYING
        stalledFrames = 0
        lastSurface = Surface.STONE
        controls.set(Ctl.STEAM_L, 0f)
        controls.set(Ctl.STEAM_R, 0f)
        for (s in 0 until Ctl.CREAK_SLOTS) silence(s)
        controls.set(Ctl.WATER, 0f)
        controls.set(Ctl.THREAT, 0f)
        controls.set(Ctl.MOOD, Mood.PLAYING.ordinal.toFloat())
        commands.fadeEffects()
    }

    /**
     * [listenerYaw] is the camera yaw, or NaN to listen along the player's own heading. While not
     * [audible], levels follow the state but one-shot effects are dropped, not saved up.
     */
    fun update(state: WorldState, events: List<GameEvent>, listenerYaw: Float, audible: Boolean = true) {
        val player = state.player
        val yaw = if (listenerYaw.isFinite()) listenerYaw else player.yaw
        earX = player.position.x
        earY = player.position.y + 1.4f
        earZ = player.position.z
        rightX = cos(yaw)
        rightZ = -sin(yaw)

        // A restart after the win must not leave the bell tolling over the new run.
        if (previousPhase == Phase.WON && state.phase != Phase.WON) commands.fadeEffects()
        previousPhase = state.phase

        moods(state)
        hazards(state)
        windups(state, audible)
        if (audible) for (i in events.indices) play(events[i], state)
        previousTime = state.time
    }

    private fun moods(state: WorldState) {
        val mood = when (state.phase) {
            Phase.PLAYING -> Mood.PLAYING
            Phase.DROWNED -> Mood.DROWNED
            Phase.WON -> Mood.WON
        }
        controls.set(Ctl.MOOD, mood.ordinal.toFloat())

        val feet = state.player.position.y
        val water = 1f - smoothstep(0.3f, 9f, feet - state.waterY)
        controls.set(Ctl.WATER, if (state.phase == Phase.WON) minOf(water, 0.25f) else water)
        val climb = level.goal.y - level.tide.startY
        controls.set(Ctl.ALTITUDE, if (climb > 1f) (feet - level.tide.startY) / climb else 0f)

        var threat = 0f
        if (state.phase == Phase.PLAYING) {
            for (i in state.enemies.indices) {
                val e = state.enemies[i]
                if (e.health <= 0 || e.pose == Pose.DEAD) continue
                val dx = e.position.x - earX
                val dz = e.position.z - earZ
                // An enemy a floor away is no danger yet.
                val dy = 2.2f * (e.position.y - feet)
                val near = 1f - smoothstep(4.5f, 15f, sqrt(dx * dx + dy * dy + dz * dz))
                val weight = if (isBoss(e.id)) 1f else 0.72f
                if (near * weight > threat) threat = near * weight
            }
        }
        controls.set(Ctl.THREAT, threat)
    }

    /** Warns once as each strike is being wound up, so it can be dodged by ear. */
    private fun windups(state: WorldState, audible: Boolean) {
        for (i in 0 until minOf(state.enemies.size, previousWindup.size)) {
            val e = state.enemies[i]
            val started = e.windup > 0f && previousWindup[i] <= 0f
            previousWindup[i] = e.windup
            if (!started || !audible || state.phase != Phase.PLAYING) continue
            locate(e.position, reference = 6f, reach = 24f)
            commands.play(Sfx.WINDUP, gain, pan, if (isBoss(e.id)) 0.72f else 1f)
        }
    }

    private fun hazards(state: WorldState) {
        val dt = state.time - previousTime
        // Several frames may show the same step; only a longer standstill counts as stopped.
        stalledFrames = if (dt == 0f) stalledFrames + 1 else 0
        val quiet = if (state.phase == Phase.PLAYING) 1f else 0.3f
        var steamL = 0f
        var steamR = 0f
        for (i in state.hazards.indices) {
            val h = state.hazards[i]
            val index = specIndex(h.id, i)
            if (index < 0) continue
            when (val spec = level.hazards[index]) {
                is Hazard.SteamVent -> if (h.value > 0.5f) {
                    // The nearest point of the column.
                    val y = earY.coerceIn(spec.base.y, spec.base.y + maxOf(spec.height, 0f))
                    locate(spec.base.x, y, spec.base.z, reference = 3f, reach = 18f)
                    steamL += gain * quiet * panLeft(pan)
                    steamR += gain * quiet * panRight(pan)
                }
                is Hazard.SwingingAnchor -> anchor(index, spec, h.value, dt, quiet)
                is Hazard.Capstan -> Unit
            }
        }
        controls.set(Ctl.STEAM_L, minOf(steamL, 1f))
        controls.set(Ctl.STEAM_R, minOf(steamR, 1f))
    }

    private fun anchor(index: Int, spec: Hazard.SwingingAnchor, angle: Float, dt: Float, quiet: Float) {
        val before = previousAngle[index]
        if (dt > 0f && dt < 0.25f && !before.isNaN()) {
            val fastest = abs(spec.amplitude) * 2f * PI.toFloat() / maxOf(spec.period, 0.1f)
            angularSpeed[index] = abs(angle - before) / dt / maxOf(fastest, 0.01f)
        } else if (dt != 0f || stalledFrames > 10) {
            angularSpeed[index] = 0f
        }
        previousAngle[index] = angle

        // Heard from a point two thirds down the chain: the shackle and the rush of the anchor.
        val along = 0.66f * spec.length
        val out = sin(angle) * along
        locate(
            spec.pivot.x - sin(spec.swingYaw) * out, spec.pivot.y - cos(angle) * along,
            spec.pivot.z - cos(spec.swingYaw) * out, reference = 3.5f, reach = 17f,
        )
        val audible = gain > 0.002f
        val slot = slotFor(index, audible)
        if (slot < 0) return
        if (!audible) {
            silence(slot)
            slotHazard[slot] = FREE
            return
        }
        controls.set(Ctl.CREAK_L + slot, gain * quiet * panLeft(pan))
        controls.set(Ctl.CREAK_R + slot, gain * quiet * panRight(pan))
        controls.set(Ctl.CREAK_SPEED + slot, angularSpeed[index])
    }

    /** An anchor keeps its slot while audible; with all slots taken, further anchors are silent. */
    private fun slotFor(index: Int, wanted: Boolean): Int {
        var free = -1
        for (s in slotHazard.indices) {
            if (slotHazard[s] == index) return s
            if (free < 0 && slotHazard[s] == FREE) free = s
        }
        if (!wanted) return -1
        if (free >= 0) slotHazard[free] = index
        return free
    }

    private fun silence(slot: Int) {
        controls.set(Ctl.CREAK_L + slot, 0f)
        controls.set(Ctl.CREAK_R + slot, 0f)
        controls.set(Ctl.CREAK_SPEED + slot, 0f)
    }

    private fun play(event: GameEvent, state: WorldState) {
        when (event) {
            is GameEvent.Step -> {
                lastSurface = event.surface
                locate(event.at, reference = 4f, reach = 22f)
                commands.play(step(event.surface), gain, pan)
            }
            is GameEvent.Landed -> {
                val speed = event.speed.coerceIn(0f, 20f)
                locate(event.at, reference = 4f, reach = 22f)
                val force = 0.25f + 0.75f * smoothstep(1f, 13f, speed)
                val body = if (speed > 11f) Sfx.LAND_HARD else Sfx.LAND
                commands.play(body, gain * force, pan, 1.15f - 0.02f * speed)
                commands.play(step(surfaceAt(event.at)), gain * force * 1.3f, pan, 0.88f)
            }
            is GameEvent.Hit -> {
                locate(event.at, reference = 5f, reach = 26f)
                commands.play(if (event.onPlayer) Sfx.HIT_PLAYER else Sfx.HIT_BRASS, gain, pan)
            }
            is GameEvent.EnemyDown -> {
                locate(event.at, reference = 6f, reach = 32f)
                if (isBoss(event.id)) commands.play(Sfx.ENEMY_DOWN, gain * 1.25f, pan, 0.74f)
                else commands.play(Sfx.ENEMY_DOWN, gain, pan)
            }
            is GameEvent.CheckpointLit -> {
                gain = 1f
                pan = 0f
                for (i in level.checkpoints.indices) {
                    val c = level.checkpoints[i]
                    if (c.id == event.id) locate(c.position, reference = 6f, reach = 40f)
                }
                commands.play(Sfx.LANTERN, gain, pan)
            }
            is GameEvent.LetterFound -> commands.play(Sfx.LETTER)
            is GameEvent.PlankCracked -> crack(event.solidId, state)
            GameEvent.Jumped -> commands.play(Sfx.JUMP, 0.9f)
            GameEvent.Swung -> commands.play(Sfx.SWING)
            GameEvent.Drowned -> commands.play(Sfx.DROWN)
            GameEvent.BellRung -> {
                locate(level.goal, reference = 40f, reach = 400f)
                commands.play(Sfx.BELL, 1f, 0.5f * pan)
            }
        }
    }

    private fun crack(solidId: Int, state: WorldState) {
        for (i in level.solids.indices) {
            val solid = level.solids[i]
            if (solid.id != solidId) continue
            var x = solid.box.center.x
            var y = solid.box.center.y
            var z = solid.box.center.z
            for (j in state.solids.indices) {
                val moved = state.solids[j]
                if (moved.id != solidId) continue
                x += moved.offset.x
                y += moved.offset.y
                z += moved.offset.z
            }
            locate(x, y, z, reference = 4.5f, reach = 24f)
            commands.play(Sfx.PLANK_CRACK, gain, pan)
            return
        }
        commands.play(Sfx.PLANK_CRACK, 0.8f)
    }

    private fun step(surface: Surface): Sfx = when (surface) {
        Surface.STONE -> Sfx.STEP_STONE
        Surface.WOOD -> Sfx.STEP_WOOD
        Surface.COPPER -> Sfx.STEP_COPPER
        Surface.PLASTER -> Sfx.STEP_PLASTER
    }

    /** Material of the static solid under [at]; on a moving platform, that of the last step. */
    private fun surfaceAt(at: Vec3): Surface {
        for (i in level.solids.indices) {
            val solid = level.solids[i]
            val c = solid.box.center
            val h = solid.box.half
            if (abs(c.y + h.y - at.y) < 0.25f &&
                abs(at.x - c.x) <= h.x + BODY_RADIUS && abs(at.z - c.z) <= h.z + BODY_RADIUS
            ) return solid.surface
        }
        return lastSurface
    }

    private fun isBoss(enemyId: Int): Boolean {
        for (i in level.enemies.indices) {
            if (level.enemies[i].id == enemyId) return level.enemies[i].kind == EnemyKind.HARBOURMASTER
        }
        return false
    }

    private fun specIndex(id: Int, guess: Int): Int {
        val specs = level.hazards
        if (guess < specs.size && specs[guess].id == id) return guess
        for (i in specs.indices) if (specs[i].id == id) return i
        return -1
    }

    private fun locate(at: Vec3, reference: Float, reach: Float) = locate(at.x, at.y, at.z, reference, reach)

    /** Sets [gain] (half at [reference] metres, zero at [reach]) and [pan] for a point. */
    private fun locate(x: Float, y: Float, z: Float, reference: Float, reach: Float) {
        val dx = x - earX
        val dy = y - earY
        val dz = z - earZ
        val d = sqrt(dx * dx + dy * dy + dz * dz)
        val ratio = d / reference
        gain = (1f - smoothstep(0.6f * reach, reach, d)) / (1f + ratio * ratio)
        // The added 2 m keep sounds at the player's own feet centred.
        pan = 0.85f * (dx * rightX + dz * rightZ) / (d + 2f)
    }

    private companion object {
        const val FREE = -1
        const val BODY_RADIUS = 0.35f
        val NO_LEVEL = LevelSpec(
            id = "", title = "", spawn = Vec3.ZERO, spawnYaw = 0f, solids = emptyList(),
            goal = Vec3(0f, 30f, 0f),
        )
    }
}
