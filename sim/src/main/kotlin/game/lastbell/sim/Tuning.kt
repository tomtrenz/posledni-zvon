package game.lastbell.sim

/** Numbers from docs/DESIGN.md first, feel numbers after. Metres and seconds. */
internal object PlayerTuning {
    const val RADIUS = 0.35f
    const val HEIGHT = 1.7f
    const val RUN_SPEED = 6f
    const val GRAVITY = 22f
    const val JUMP_SPEED = 8.6f
    const val COYOTE = 0.10f
    const val JUMP_BUFFER = 0.12f
    const val STEP_UP = 0.3f
    const val LEDGE_MIN = 1.05f
    const val LEDGE_MAX = 2.2f
    const val CLIMB_TIME = 0.45f
    const val DODGE_TIME = 0.40f
    const val DODGE_SAFE = 0.30f
    const val DODGE_DISTANCE = 3.2f
    const val ATTACK_TIME = 0.42f
    const val ATTACK_HIT = 0.16f
    const val ATTACK_REACH = 2f
    const val MAX_HEALTH = 4
    const val HURT_SAFE = 1f
    const val STEP_LENGTH = 2.1f
    const val FATAL_FALL = 9f

    const val MAX_FALL_SPEED = 30f
    const val GROUND_ACCEL = 55f
    const val GROUND_BRAKE = 70f
    const val AIR_ACCEL = 26f
    const val AIR_BRAKE = 9f
    const val TURN_GROUND = 14f
    const val TURN_AIR = 9f
    const val TURN_ATTACK = 22f
    const val STICK_DEADZONE = 0.08f

    /** Feet hang this far below the grabbed edge. */
    const val HANG_DROP = 1.85f
    const val LEDGE_REACH = 0.24f
    const val LEDGE_FACING = 0.6f
    const val HANG_SETTLE = 0.10f
    const val REGRAB_DELAY = 0.4f

    const val ACTION_BUFFER = 0.15f
    const val DODGE_REST = 0.15f
    const val ATTACK_WALK = 0.35f
    const val ASSIST_RANGE = 3.4f
    const val ASSIST_COS = 0.25f
    const val LUNGE_SPEED = 3.5f
    const val HURT_LOCK = 0.28f
    const val HURT_BRAKE = 18f
    const val RESPAWN_SAFE = 1.5f
}

internal object WorldTuning {
    const val STEP = 1.0 / 120.0
    const val MAX_FRAME = 0.25f

    const val PLANK_FALL_GRAVITY = 14f
    const val PLANK_VISIBLE_FALL = 1.2f
    const val PLANK_RETURN = 4f

    const val DROWN_DEPTH = 0.6f
    const val RESPAWN_WATER_DROP = 6f
    const val TIDE_NEAR = 5f
    const val TIDE_FAR = 16f

    const val CHECKPOINT_RANGE = 1.8f
    const val CHECKPOINT_RISE = 1.6f
    const val LETTER_RANGE = 1.1f
    const val GOAL_RANGE = 2.5f
    const val GOAL_RISE = 3f

    const val HAZARD_PUSH = 5f
    const val HAZARD_POP = 2.5f
    const val STRIKE_PUSH = 5f
    const val SINK_SPEED = 1.2f
    const val SINK_DEPTH = 6f
}
