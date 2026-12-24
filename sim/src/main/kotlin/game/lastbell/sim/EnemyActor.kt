package game.lastbell.sim

import game.lastbell.core.ActorState
import game.lastbell.core.EnemySpawn
import game.lastbell.core.GameEvent
import game.lastbell.core.Pose
import game.lastbell.core.Vec3
import kotlin.math.abs
import kotlin.math.cos

/**
 * One enemy. During the windup the pose stays IDLE while ActorState.windup grows from 0 to 1;
 * the pose turns to ATTACK in the instant the strike lands.
 */
internal class EnemyActor(
    val spawn: EnemySpawn,
    private val collider: Collider,
    private val field: SolidField,
) {
    enum class Mind { CALM, CHASE, WINDUP, RECOVER, STAGGER, DEAD }

    val traits = EnemyTraits.of(spawn.kind)
    val body = Body(traits.radius, traits.height)
    var health = spawn.kind.health; private set
    var mind = Mind.CALM; private set
    val alive: Boolean get() = mind != Mind.DEAD

    private var mindTime = 0f
    private var poiseLeft = 0f
    private var pose = Pose.IDLE
    private var poseTime = 0f
    private var home: RuntimeSolid? = null

    init { reset() }

    /** Seconds until the running windup lands, or null. */
    val strikeIn: Float? get() = if (mind == Mind.WINDUP) traits.windup - mindTime else null

    /** Back to the starting place with full health. A defeated enemy stays down. */
    fun reset() {
        if (!alive) return
        body.teleport(spawn.position, spawn.yaw)
        health = spawn.kind.health
        poiseLeft = 0f
        think(Mind.CALM)
        pose = Pose.IDLE
        poseTime = 0f
        home = field.all
            .filter { it.covers(body.x, body.z) && it.maxY - body.y in -1.5f..0.5f }
            .maxByOrNull { it.maxY }
        home?.let { body.y = it.maxY }
        body.remember()
    }

    fun ride() {
        val floor = home ?: return
        if (floor.mover == null) return
        body.x += floor.stepX
        body.y += floor.stepY
        body.z += floor.stepZ
    }

    /**
     * Returns true in the substep in which a strike lands. [mayStrike] says whether a strike
     * landing after the given number of seconds would come at a fair moment.
     */
    fun tick(dt: Float, player: PlayerController, hostile: Boolean, mayStrike: (Float) -> Boolean): Boolean {
        mindTime += dt
        poseTime += dt
        poiseLeft = (poiseLeft - dt).coerceAtLeast(0f)
        if (!alive) return false
        collider.gather(body, 2.5f)

        val dx = player.body.x - body.x
        val dz = player.body.z - body.z
        val dy = player.body.y - body.y
        val distance = length2(dx, dz)
        var landed = false
        var moving = false

        when (mind) {
            Mind.CALM ->
                if (hostile && distance <= SIGHT && abs(dy) <= SIGHT_RISE) think(Mind.CHASE)
                else moving = goHome(dt)

            Mind.CHASE ->
                if (!hostile || distance > LOSE_SIGHT || abs(dy) > SIGHT_RISE + 0.5f) {
                    think(Mind.CALM)
                } else {
                    face(dx, dz, traits.turn * dt)
                    if (distance > traits.engage * 0.9f) {
                        moving = walk(dx / distance, dz / distance, traits.speed * dt)
                    }
                    // Never against somebody in mid-jump: a landing player gets the whole windup to react.
                    val ready = distance <= traits.engage && abs(dy) <= 1f && player.body.grounded &&
                        facing(dx, dz, distance, START_COS) && player.hurtGuard < traits.windup
                    if (ready && mayStrike(traits.windup)) think(Mind.WINDUP)
                }

            Mind.WINDUP -> {
                // Aim is locked for the last part, so a sidestep or a dodge gets away.
                if (mindTime < traits.windup * AIM_LOCK) face(dx, dz, traits.turn * 0.5f * dt)
                if (mindTime >= traits.windup) {
                    landed = hostile
                    think(Mind.RECOVER)
                }
            }

            Mind.RECOVER -> if (mindTime >= traits.recover) think(Mind.CHASE)

            Mind.STAGGER -> {
                val fade = 1f - mindTime / traits.stagger
                if (fade > 0f) push(body.vx * fade * dt, body.vz * fade * dt)
                if (mindTime >= traits.stagger) think(Mind.CHASE)
            }

            Mind.DEAD -> Unit
        }

        show(
            when {
                mind == Mind.STAGGER -> Pose.HURT
                mind == Mind.RECOVER && mindTime < SWING_POSE -> Pose.ATTACK
                moving -> Pose.RUN
                else -> Pose.IDLE
            },
        )
        return landed
    }

    fun reaches(player: PlayerController): Boolean {
        val p = player.body
        val dx = p.x - body.x
        val dz = p.z - body.z
        val distance = length2(dx, dz)
        if (distance > traits.reach || p.y - body.y !in -1f..1.1f) return false
        if (!facing(dx, dz, distance, HIT_COS)) return false
        return collider.clear(body.x, body.y + 1f, body.z, p.x, p.y + 1f, p.z)
    }

    fun takeHit(fromX: Float, fromZ: Float, events: MutableList<GameEvent>) {
        if (!alive) return
        health -= 1
        events += GameEvent.Hit(Vec3(body.x, body.y + traits.height * 0.6f, body.z), onPlayer = false)
        if (health <= 0) {
            think(Mind.DEAD)
            show(Pose.DEAD)
            events += GameEvent.EnemyDown(spawn.id, body.position)
            return
        }
        if (mind == Mind.CALM) think(Mind.CHASE)
        if (poiseLeft > 0f || (mind == Mind.WINDUP && traits.steadyWindup)) return
        val dx = body.x - fromX
        val dz = body.z - fromZ
        val d = length2(dx, dz).coerceAtLeast(0.01f)
        body.vx = dx / d * traits.knockback
        body.vz = dz / d * traits.knockback
        poiseLeft = traits.poise
        think(Mind.STAGGER)
        pose = Pose.HURT
        poseTime = 0f
    }

    /** Moves by a small offset but never off the floor. Returns whether it moved at all. */
    fun push(dx: Float, dz: Float): Boolean {
        val x = body.x
        val z = body.z
        when {
            standsAt(x + dx, z + dz) -> { collider.moveX(body, dx); collider.moveZ(body, dz) }
            standsAt(x + dx, z) -> collider.moveX(body, dx)
            standsAt(x, z + dz) -> collider.moveZ(body, dz)
        }
        return body.x != x || body.z != z
    }

    private fun walk(dirX: Float, dirZ: Float, step: Float): Boolean = push(dirX * step, dirZ * step)

    private fun goHome(dt: Float): Boolean {
        // On a mover there is no fixed place to return to; it just waits where it is.
        val rides = home?.mover != null
        val dx = if (rides) 0f else spawn.position.x - body.x
        val dz = if (rides) 0f else spawn.position.z - body.z
        val distance = length2(dx, dz)
        if (distance < 0.15f) {
            body.yaw = turnTowards(body.yaw, spawn.yaw, traits.turn * 0.5f * dt)
            return false
        }
        face(dx, dz, traits.turn * dt)
        return walk(dx / distance, dz / distance, traits.speed * 0.6f * dt)
    }

    /** Both feet must rest on firm floor level with home. From a tight spawn it may walk further in. */
    private fun standsAt(x: Float, z: Float): Boolean {
        val r = traits.radius * 0.7f
        if (floorAt(x - r, z - r) && floorAt(x + r, z - r) && floorAt(x - r, z + r) && floorAt(x + r, z + r)) return true
        val floor = home ?: return false
        if (!floorAt(x, z)) return false
        val cx = (floor.minX + floor.maxX) / 2
        val cz = (floor.minZ + floor.maxZ) / 2
        return length2(x - cx, z - cz) < length2(body.x - cx, body.z - cz)
    }

    private fun floorAt(x: Float, z: Float): Boolean {
        for (i in collider.near.indices) {
            val s = collider.near[i]
            if (s !== home && (s.mover != null || s.spec.collapseAfter != null)) continue
            if (abs(s.maxY - body.y) <= 0.06f && s.covers(x, z)) return true
        }
        return false
    }

    private fun face(dx: Float, dz: Float, maxTurn: Float) {
        if (length2(dx, dz) > 0.05f) body.yaw = turnTowards(body.yaw, yawOf(dx, dz), maxTurn)
    }

    private fun facing(dx: Float, dz: Float, distance: Float, minCos: Float): Boolean =
        distance < 0.3f || cos(yawOf(dx, dz) - body.yaw) >= minCos

    private fun think(next: Mind) {
        mind = next
        mindTime = 0f
    }

    private fun show(next: Pose) {
        if (next == pose) return
        pose = next
        poseTime = 0f
    }

    fun snapshot(blend: Float) = ActorState(
        id = spawn.id,
        position = body.blended(blend),
        yaw = body.blendedYaw(blend),
        pose = pose,
        poseTime = poseTime,
        health = health,
        windup = if (mind == Mind.WINDUP) (mindTime / traits.windup).coerceIn(0f, 1f) else 0f,
    )

    private companion object {
        const val SIGHT = 8f
        const val LOSE_SIGHT = 10f
        const val SIGHT_RISE = 2.5f
        const val START_COS = 0.88f
        const val HIT_COS = 0.6f
        const val AIM_LOCK = 0.6f
        const val SWING_POSE = 0.35f
    }
}
