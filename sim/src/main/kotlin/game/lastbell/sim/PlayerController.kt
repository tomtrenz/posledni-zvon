package game.lastbell.sim

import game.lastbell.core.ActorState
import game.lastbell.core.GameEvent
import game.lastbell.core.Pose
import game.lastbell.core.Surface
import game.lastbell.core.Vec3
import kotlin.math.abs
import kotlin.math.max

/** What the player wants in one substep, already turned into world directions. */
internal class Intent {
    var x = 0f
    var z = 0f
    /** 0..1, how far the stick is pushed; [x] and [z] have this length. */
    var strength = 0f
    var jump = false
    var attack = false
    var dodge = false

    fun clear() { x = 0f; z = 0f; strength = 0f; releaseButtons() }
    fun releaseButtons() { jump = false; attack = false; dodge = false }
}

/** Finds something worth hitting for the aim assist. */
internal fun interface TargetFinder {
    fun find(from: Body, dirX: Float, dirZ: Float): Body?
}

/** Mira: running, jumping, ledges, dodge and swing. Knows nothing about enemies or hazards. */
internal class PlayerController(
    private val collider: Collider,
    private val field: SolidField,
    private val events: MutableList<GameEvent>,
) {
    private enum class Mode { MOVE, HANG, CLIMB, DODGE, ATTACK, HURT, DEAD }

    val body = Body(PlayerTuning.RADIUS, PlayerTuning.HEIGHT)
    var health = PlayerTuning.MAX_HEALTH; private set
    var safeY = 0f; private set
    /** True in the one substep in which a swing lands. */
    var strikeLanded = false; private set
    /** Seconds of protection left after being hurt. */
    var hurtGuard = 0f; private set

    private var mode = Mode.MOVE
    private var modeTime = 0f
    private var pose = Pose.IDLE
    private var poseTime = 0f

    private var jumpBuffer = 0f
    private var attackBuffer = 0f
    private var dodgeBuffer = 0f
    private var airTime = 0f
    private var jumped = false
    private var regrab = 0f
    private var dodgeRest = 0f
    private var stride = 0f

    private var ledge: Ledge? = null
    private var climbDX = 0f
    private var climbDY = 0f
    private var climbDZ = 0f
    private var dodgeX = 0f
    private var dodgeZ = 0f
    private var target: Body? = null
    private var strikeDone = false

    val alive: Boolean get() = mode != Mode.DEAD
    val dodging: Boolean get() = mode == Mode.DODGE
    val onWall: Boolean get() = mode == Mode.HANG || mode == Mode.CLIMB

    fun place(at: Vec3, yaw: Float, guard: Float) {
        body.teleport(at, yaw)
        health = PlayerTuning.MAX_HEALTH
        safeY = at.y
        strikeLanded = false
        hurtGuard = guard
        enter(Mode.MOVE)
        pose = Pose.IDLE; poseTime = 0f
        jumpBuffer = 0f; attackBuffer = 0f; dodgeBuffer = 0f
        airTime = 0f; jumped = false; regrab = 0f; dodgeRest = 0f; stride = 0f
        ledge = null; target = null
    }

    fun heal() { health = PlayerTuning.MAX_HEALTH }

    fun die() {
        if (mode == Mode.DEAD) return
        health = 0
        ledge = null
        enter(Mode.DEAD)
        show(Pose.DEAD)
    }

    /** Follows whatever the player stands on or holds. Run after the solids have moved. */
    fun ride() {
        collider.gather(body, GATHER)
        val hold = ledge
        val carrier = if (hold != null && onWall) hold.solid else if (body.grounded) body.ground else null
        if (carrier?.mover != null && carrier.active) {
            collider.moveX(body, carrier.stepX)
            collider.moveZ(body, carrier.stepZ)
            if (onWall) body.y += carrier.stepY else body.y = carrier.maxY
        }
        collider.pushOut(body, carrier)
    }

    fun tick(dt: Float, intent: Intent, targets: TargetFinder) {
        strikeLanded = false
        modeTime += dt
        hurtGuard = max(0f, hurtGuard - dt)
        regrab = max(0f, regrab - dt)
        dodgeRest = max(0f, dodgeRest - dt)
        jumpBuffer = if (intent.jump) PlayerTuning.JUMP_BUFFER else max(0f, jumpBuffer - dt)
        attackBuffer = if (intent.attack) PlayerTuning.ACTION_BUFFER else max(0f, attackBuffer - dt)
        dodgeBuffer = if (intent.dodge) PlayerTuning.ACTION_BUFFER else max(0f, dodgeBuffer - dt)

        when (mode) {
            Mode.HANG -> hang(dt, intent)
            Mode.CLIMB -> climb(dt)
            else -> {
                act(intent, targets)
                steer(dt, intent)
                travel(dt)
                if (!body.grounded && mode == Mode.MOVE && regrab <= 0f) {
                    LedgeFinder.find(collider, body, intent.x, intent.z)?.let(::grab)
                }
            }
        }
        poseTime += dt
        show(choosePose())
    }

    // --- Decisions -------------------------------------------------------------------------

    private fun act(intent: Intent, targets: TargetFinder) {
        when (mode) {
            Mode.DODGE -> if (modeTime >= PlayerTuning.DODGE_TIME - TICK_SLACK) {
                limitSpeed(PlayerTuning.RUN_SPEED * intent.strength)
                dodgeRest = PlayerTuning.DODGE_REST
                enter(Mode.MOVE)
            }
            Mode.HURT -> if (modeTime >= PlayerTuning.HURT_LOCK) enter(Mode.MOVE)
            Mode.ATTACK -> {
                if (!strikeDone && modeTime >= PlayerTuning.ATTACK_HIT - TICK_SLACK) { strikeDone = true; strikeLanded = true }
                if (modeTime >= PlayerTuning.ATTACK_TIME - TICK_SLACK) enter(Mode.MOVE)
            }
            else -> Unit
        }

        val free = mode == Mode.MOVE || (mode == Mode.ATTACK && strikeDone)
        val lateDodge = mode == Mode.DODGE && modeTime >= PlayerTuning.DODGE_SAFE
        if ((free || lateDodge) && jumpBuffer > 0f && canJump()) jump()
        if (free && dodgeBuffer > 0f && body.grounded && dodgeRest <= 0f) startDodge(intent)
        if (mode == Mode.MOVE && attackBuffer > 0f) startAttack(intent, targets)
    }

    private fun canJump() = !jumped && (body.grounded || airTime <= PlayerTuning.COYOTE + TICK_SLACK)

    private fun jump() {
        limitSpeed(PlayerTuning.RUN_SPEED)
        val floor = body.ground
        if (body.grounded && floor?.mover != null) {
            val perSecond = (1.0 / WorldTuning.STEP).toFloat()
            body.vx += floor.stepX * perSecond
            body.vz += floor.stepZ * perSecond
        }
        body.vy = PlayerTuning.JUMP_SPEED
        body.grounded = false
        body.ground = null
        jumped = true
        jumpBuffer = 0f
        airTime = 0f
        enter(Mode.MOVE)
        events += GameEvent.Jumped
    }

    private fun startDodge(intent: Intent) {
        val moving = intent.strength > 0f
        val forward = Vec3.fromYaw(body.yaw)
        dodgeX = if (moving) intent.x / intent.strength else forward.x
        dodgeZ = if (moving) intent.z / intent.strength else forward.z
        body.yaw = yawOf(dodgeX, dodgeZ)
        dodgeBuffer = 0f
        enter(Mode.DODGE)
    }

    private fun startAttack(intent: Intent, targets: TargetFinder) {
        val forward = Vec3.fromYaw(body.yaw)
        val moving = intent.strength > 0f
        val dirX = if (moving) intent.x / intent.strength else forward.x
        val dirZ = if (moving) intent.z / intent.strength else forward.z
        target = targets.find(body, dirX, dirZ)
        attackBuffer = 0f
        strikeDone = false
        enter(Mode.ATTACK)
        poseTime = 0f
        events += GameEvent.Swung
    }

    /** Takes a hit from a direction. Returns false when the player was protected. */
    fun damage(pushX: Float, pushZ: Float, push: Float, pop: Float): Boolean {
        val rolling = mode == Mode.DODGE && modeTime <= PlayerTuning.DODGE_SAFE
        if (hurtGuard > 0f || rolling || mode == Mode.CLIMB || mode == Mode.DEAD) return false
        health -= 1
        hurtGuard = PlayerTuning.HURT_SAFE
        if (mode != Mode.HANG) {
            body.vx = pushX * push
            body.vz = pushZ * push
            if (pop > 0f) { body.vy = pop; body.grounded = false; body.ground = null; jumped = true }
            enter(Mode.HURT)
        }
        events += GameEvent.Hit(Vec3(body.x, body.y + 1f, body.z), onPlayer = true)
        return true
    }

    // --- Movement --------------------------------------------------------------------------

    private fun steer(dt: Float, intent: Intent) {
        val speed = PlayerTuning.RUN_SPEED
        var wantX = intent.x * speed
        var wantZ = intent.z * speed
        var rate = when {
            body.grounded -> if (intent.strength > 0f) PlayerTuning.GROUND_ACCEL else PlayerTuning.GROUND_BRAKE
            else -> if (intent.strength > 0f) PlayerTuning.AIR_ACCEL else PlayerTuning.AIR_BRAKE
        }
        when (mode) {
            Mode.DODGE -> {
                // Starts fast and eases out; the profile integrates to exactly DODGE_DISTANCE.
                val t = (modeTime - dt / 2f) / PlayerTuning.DODGE_TIME
                val v = PlayerTuning.DODGE_DISTANCE / PlayerTuning.DODGE_TIME * (1.4f - 0.8f * t.coerceIn(0f, 1f))
                body.vx = dodgeX * v
                body.vz = dodgeZ * v
                return
            }
            Mode.HURT, Mode.DEAD -> {
                wantX = 0f; wantZ = 0f
                rate = if (body.grounded) PlayerTuning.HURT_BRAKE else 4f
            }
            Mode.ATTACK -> {
                val aim = target
                if (aim != null) {
                    val dx = aim.x - body.x
                    val dz = aim.z - body.z
                    val gap = length2(dx, dz)
                    if (gap > 0.01f) body.yaw = turnTowards(body.yaw, yawOf(dx, dz), PlayerTuning.TURN_ATTACK * dt)
                    if (body.grounded) {
                        val lunge = !strikeDone && gap > aim.radius + body.radius + 0.5f && floorAhead(dx / gap, dz / gap)
                        wantX = if (lunge) dx / gap * PlayerTuning.LUNGE_SPEED else 0f
                        wantZ = if (lunge) dz / gap * PlayerTuning.LUNGE_SPEED else 0f
                    }
                } else {
                    if (intent.strength > 0f && !strikeDone) {
                        body.yaw = turnTowards(body.yaw, yawOf(intent.x, intent.z), PlayerTuning.TURN_ATTACK * dt)
                    }
                    if (body.grounded) {
                        wantX *= PlayerTuning.ATTACK_WALK
                        wantZ *= PlayerTuning.ATTACK_WALK
                    }
                }
            }
            else -> if (intent.strength > 0f) {
                val turn = if (body.grounded) PlayerTuning.TURN_GROUND else PlayerTuning.TURN_AIR
                body.yaw = turnTowards(body.yaw, yawOf(intent.x, intent.z), turn * dt)
            }
        }
        val dvx = wantX - body.vx
        val dvz = wantZ - body.vz
        val change = length2(dvx, dvz)
        val part = if (change <= rate * dt) 1f else rate * dt / change
        body.vx += dvx * part
        body.vz += dvz * part
    }

    private fun floorAhead(dirX: Float, dirZ: Float): Boolean {
        val x = body.x + dirX * 0.5f
        val z = body.z + dirZ * 0.5f
        for (i in collider.near.indices) {
            val s = collider.near[i]
            if (s.covers(x, z) && abs(s.maxY - body.y) <= PlayerTuning.STEP_UP) return true
        }
        return false
    }

    private fun travel(dt: Float) {
        val wasGrounded = body.grounded
        val fromX = body.x
        val fromZ = body.z
        collider.walk(body, body.vx * dt, body.vz * dt, canStep = wasGrounded)

        val dy = body.vy * dt - 0.5f * PlayerTuning.GRAVITY * dt * dt
        body.vy = max(body.vy - PlayerTuning.GRAVITY * dt, -PlayerTuning.MAX_FALL_SPEED)
        val impact = -body.vy
        var floor: RuntimeSolid? = null
        if (dy > 0f) {
            if (collider.moveY(body, dy) != null) body.vy = 0f
        } else {
            floor = collider.moveY(body, dy)
            if (floor == null && wasGrounded) {
                // Walk down low steps instead of hopping off them.
                floor = collider.groundBelow(body, PlayerTuning.STEP_UP + Collider.SKIN)
                if (floor != null) body.y = floor.maxY
            }
        }

        if (floor == null) {
            body.grounded = false
            body.ground = null
            airTime += dt
            return
        }
        body.vy = 0f
        body.grounded = true
        body.ground = floor
        airTime = 0f
        jumped = false
        safeY = body.y
        field.press(floor, events)
        if (!wasGrounded && impact > QUIET_LANDING) {
            events += GameEvent.Landed(body.position, impact)
            stride = 0f
        }
        val moved = length2(body.x - fromX, body.z - fromZ)
        if (mode == Mode.MOVE) countSteps(moved, floor.spec.surface)
    }

    private fun countSteps(moved: Float, surface: Surface) {
        stride += moved
        if (stride < PlayerTuning.STEP_LENGTH) return
        stride -= PlayerTuning.STEP_LENGTH
        events += GameEvent.Step(body.position, surface)
    }

    private fun limitSpeed(limit: Float) {
        val speed = length2(body.vx, body.vz)
        if (speed <= limit || speed < 1e-4f) return
        body.vx *= limit / speed
        body.vz *= limit / speed
    }

    // --- Ledges ----------------------------------------------------------------------------

    private fun grab(found: Ledge) {
        ledge = found
        body.vx = 0f; body.vy = 0f; body.vz = 0f
        body.yaw = yawOf(found.inX, found.inZ)
        jumped = false
        enter(Mode.HANG)
        field.press(found.solid, events)
    }

    private fun hang(dt: Float, intent: Intent) {
        val hold = ledge
        if (hold == null || !hold.solid.active) { letGo(); return }
        collider.moveX(body, approach(body.x, hold.hangX, HANG_SLIDE * dt) - body.x)
        collider.moveZ(body, approach(body.z, hold.hangZ, HANG_SLIDE * dt) - body.z)
        collider.moveY(body, approach(body.y, hold.edgeY - PlayerTuning.HANG_DROP, HANG_SLIDE * dt) - body.y)

        val towards = intent.x * hold.inX + intent.z * hold.inZ
        when {
            jumpBuffer > 0f || (towards > 0.5f && modeTime >= PlayerTuning.HANG_SETTLE) -> startClimb(hold)
            (towards < -0.5f && modeTime >= PlayerTuning.HANG_SETTLE) || dodgeBuffer > 0f -> { dodgeBuffer = 0f; letGo() }
        }
    }

    private fun letGo() {
        ledge = null
        regrab = PlayerTuning.REGRAB_DELAY
        airTime = PlayerTuning.COYOTE * 2f
        body.vx = 0f; body.vy = 0f; body.vz = 0f
        body.grounded = false
        body.ground = null
        enter(Mode.MOVE)
    }

    private fun startClimb(hold: Ledge) {
        jumpBuffer = 0f
        climbDX = body.x - hold.solid.minX
        climbDY = body.y - hold.solid.maxY
        climbDZ = body.z - hold.solid.minZ
        enter(Mode.CLIMB)
    }

    /** Up first, then over the edge. The space was checked when the ledge was found. */
    private fun climb(dt: Float) {
        val hold = ledge
        if (hold == null || !hold.solid.active) { letGo(); return }
        val s = hold.solid
        val t = (modeTime / PlayerTuning.CLIMB_TIME).coerceAtMost(1f)
        val up = smooth(t / 0.7f)
        val over = smooth((t - 0.45f) / 0.55f)
        body.y = s.maxY + climbDY * (1f - up)
        body.x = lerp(s.minX + climbDX, hold.standX, over)
        body.z = lerp(s.minZ + climbDZ, hold.standZ, over)
        if (modeTime < PlayerTuning.CLIMB_TIME - dt * 0.5f) return
        body.x = hold.standX; body.y = s.maxY; body.z = hold.standZ
        body.vx = 0f; body.vy = 0f; body.vz = 0f
        body.grounded = true
        body.ground = s
        safeY = body.y
        airTime = 0f
        ledge = null
        enter(Mode.MOVE)
    }

    // --- Pose ------------------------------------------------------------------------------

    private fun enter(next: Mode) {
        mode = next
        modeTime = 0f
        if (next != Mode.ATTACK) target = null
    }

    private fun show(next: Pose) {
        if (next == pose) return
        pose = next
        poseTime = 0f
    }

    private fun choosePose(): Pose = when (mode) {
        Mode.DEAD -> Pose.DEAD
        Mode.HURT -> Pose.HURT
        Mode.HANG -> Pose.HANG
        Mode.CLIMB -> Pose.CLIMB
        Mode.DODGE -> Pose.DODGE
        Mode.ATTACK -> Pose.ATTACK
        Mode.MOVE -> when {
            body.grounded -> if (length2(body.vx, body.vz) > 0.4f) Pose.RUN else Pose.IDLE
            body.vy > 0f -> Pose.JUMP
            !jumped && airTime < 0.05f && (pose == Pose.RUN || pose == Pose.IDLE) -> pose
            else -> Pose.FALL
        }
    }

    fun snapshot(blend: Float) =
        ActorState(PLAYER_ID, body.blended(blend), body.blendedYaw(blend), pose, poseTime, health)

    private companion object {
        const val PLAYER_ID = 0
        const val GATHER = 3f
        const val HANG_SLIDE = 6f
        const val QUIET_LANDING = 1.5f
        /** Half a substep: times fall on the nearest tick in spite of float rounding. */
        const val TICK_SLACK = 0.004f
    }
}
