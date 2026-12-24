package game.lastbell.sim

import game.lastbell.core.GameEvent
import game.lastbell.core.LevelSpec
import game.lastbell.core.Phase
import game.lastbell.core.WorldState
import kotlin.math.abs
import kotlin.math.max

/** One run through a level. Advances by fixed substeps; restarting simply makes a new one. */
internal class World(private val level: LevelSpec, private val events: MutableList<GameEvent>) {
    private val field = SolidField(level)
    private val collider = Collider(field)
    private val player = PlayerController(collider, field, events)
    private val enemies = EnemySystem(level, collider, field, events)
    private val hazards = HazardSystem(level.hazards)
    private val pickups = Pickups(level, events)
    private val tide = TideModel(level.tide)
    private val idle = Intent()

    private var ticks = 0L
    private var phase = Phase.PLAYING

    init { player.place(level.spawn, level.spawnYaw, guard = 0f) }

    fun tick(intent: Intent) {
        ticks++
        val dt = WorldTuning.STEP.toFloat()
        val time = ticks * WorldTuning.STEP
        val playing = phase == Phase.PLAYING

        player.body.remember()
        enemies.remember()
        field.advance(time, dt, player.body)
        enemies.ride()
        enemies.tick(dt, player, hostile = playing)
        if (!sunk()) {
            player.ride()
            player.tick(dt, if (playing) intent else idle, enemies)
            enemies.block(dt, player)
        }
        if (playing) judge(dt, time) else if (!player.alive) sink()
    }

    /** Everything that can hurt, reward or end the run. */
    private fun judge(dt: Float, time: Double) {
        if (player.strikeLanded) {
            enemies.receiveSwing(player)
            if (enemies.bellIsFree && nearGoal()) {
                phase = Phase.WON
                events += GameEvent.BellRung
                return
            }
        }
        hazards.tick(time, player)
        pickups.tick(player)
        tide.tick(dt, player.body.y)
        val fell = player.body.y < player.safeY - PlayerTuning.FATAL_FALL
        if (fell || player.health <= 0 || tide.drowns(player.body.y)) {
            phase = Phase.DROWNED
            player.die()
            events += GameEvent.Drowned
        }
    }

    fun respawn() {
        val lantern = pickups.checkpoint
        val at = lantern?.position ?: level.spawn
        field.restoreAll()
        enemies.regroup()
        tide.lowerBelow(at.y)
        player.place(at, lantern?.yaw ?: level.spawnYaw, PlayerTuning.RESPAWN_SAFE)
        phase = Phase.PLAYING
    }

    private fun nearGoal(): Boolean {
        val b = player.body
        return length2(b.x - level.goal.x, b.z - level.goal.z) <= WorldTuning.GOAL_RANGE &&
            abs(level.goal.y - b.y) <= WorldTuning.GOAL_RISE
    }

    private fun sunk() = !player.alive && player.body.y < tide.y - WorldTuning.SINK_DEPTH

    private fun sink() {
        if (player.body.y < tide.y) player.body.vy = max(player.body.vy, -WorldTuning.SINK_SPEED)
    }

    /** [blend] is how far between the last two substeps the picture lies, 0..1. */
    fun snapshot(blend: Float): WorldState {
        val lag = (1f - blend) * WorldTuning.STEP.toFloat()
        val time = max(0.0, ticks * WorldTuning.STEP - lag)
        return WorldState(
            time = time.toFloat(),
            phase = phase,
            player = player.snapshot(blend),
            enemies = enemies.snapshot(blend),
            solids = field.snapshot(time, lag),
            hazards = hazards.snapshot(time),
            waterY = tide.y,
            checkpointId = pickups.checkpoint?.id,
            collectedLetters = pickups.letters,
        )
    }
}
