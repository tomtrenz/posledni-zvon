package game.lastbell.levels

import game.lastbell.core.LevelSpec
import game.lastbell.core.Surface.COPPER
import game.lastbell.core.Surface.PLASTER
import game.lastbell.core.Surface.WOOD
import game.lastbell.core.Vec3

private const val ROOF = 27.6f

/**
 * Level 1. The path climbs a bell tower anticlockwise, a little over two and a half turns.
 * Corners (u = 10) are the resting places with a view; the lessons happen along the sides.
 */
val zvonice: LevelSpec = level("zvonice", "Zvonice") {
    block(Vec3(-7.5f, -12f, -7.5f), Vec3(7.5f, ROOF, 7.5f), PLASTER) // the tower

    // Quay: jumping. The first gap has a floor to climb back from, the second does not.
    spawn(side = 0, u = -10f, top = 0f)
    platform(side = 0, u = -12.5f..-2f, top = 0f, thick = 3f)
    extra(side = 0, u = -2f..0f, top = -1.4f, depth = 5f, thick = 1.6f)
    platform(side = 0, u = 0f..4f, top = 0.4f, thick = 2.4f)
    platform(side = 0, u = 6.5f..12.5f, top = 0.8f, thick = 1.5f)
    crowsNest(side = 0, u = -8f..-6f, top = 0.6f, out = 5.5f)

    // Terraces: a ledge from standing ground, then a ledge across a gap.
    platform(side = 1, u = -5.5f..-1f, top = 1.2f)
    platform(side = 1, u = -1f..5f, top = 3.2f, thick = 3f)
    platform(side = 1, u = 6.5f..12.5f, top = 5.2f, thick = 3f) { checkpoint(u = 10f) }
    crowsNest(side = 1, u = 2f..4f, top = 4.2f, out = 4.5f)

    // Rotten footbridge: one board over a gap that can be jumped anyway, then three in a row.
    plank(side = 2, u = -7.5f..-4.9f, top = 5.2f, collapseAfter = 1.2f)
    platform(side = 2, u = -4.9f..-1.5f, top = 5.2f)
    plank(side = 2, u = -0.9f..1.3f, top = 5.5f)
    plank(side = 2, u = 1.9f..4.1f, top = 5.8f)
    plank(side = 2, u = 4.7f..6.9f, top = 6.1f)
    platform(side = 2, u = 7.5f..12.5f, top = 6.6f)
    crowsNest(side = 2, u = 1.5f..3.5f, top = 6f, out = 4f)

    // Diver's terrace: the first fight, on wide ground. A letter hides below the outer edge.
    platform(side = 3, u = -5.5f..4f, top = 7.2f, thick = 2f) { diver(u = 1.5f) }
    crowsNest(side = 3, u = -5f..-3f, top = 5.6f, out = 4f)
    platform(side = 3, u = 4f..12.5f, top = 9.2f, thick = 3f) { checkpoint(u = 10f) }

    // Boiler walk: a vent to walk around, then two that fill the walkway.
    platform(side = 0, u = -5.5f..-0.5f, top = 9.6f) { steam(u = -3f, out = 1.4f) }
    platform(side = 0, u = -0.5f..6f, top = 9.6f, depth = 2.4f, surface = COPPER) {
        steam(u = 1f, out = -1.3f)
        steam(u = 4.4f, out = -1.3f, phase = 0.5f)
    }
    platform(side = 0, u = 7.5f..12.5f, top = 11f, thick = 1.8f) { checkpoint(u = 10f) }
    crowsNest(side = 0, u = 0.5f..2.5f, top = 10.2f, out = 5f)

    // Anchors: one across a wide deck, then two across a bridge 1.6 m wide.
    platform(side = 1, u = -7.5f..-1f, top = 11f) { anchor(u = -4f) }
    platform(side = 1, u = -1f..2f, top = 11.25f)
    platform(side = 1, u = 2f..7.5f, top = 11.5f, depth = 1.6f, out = 0.5f, surface = WOOD) {
        anchor(u = 3.6f)
        anchor(u = 6f, phase = 0.5f)
    }
    platform(side = 1, u = 7.5f..12.5f, top = 11.75f)
    crowsNest(side = 1, u = -1.5f..0.5f, top = 11.5f, out = 5f)

    // Ferry: a ride along the wall, then a ledge.
    ferry(side = 2, u = -5.5f..-2.5f, top = 11.75f, distance = 5f, period = 7f)
    platform(side = 2, u = 4.5f..7f, top = 12.1f)
    platform(side = 2, u = 7f..12.5f, top = 14.3f, thick = 2.8f) { checkpoint(u = 10f) }
    crowsNest(side = 2, u = 0f..2f, top = 12.2f, out = 5f)

    // Capstans: the route keeps to the wall, where each bar has to be jumped once.
    platform(side = 3, u = -5.5f..0.5f, top = 14.3f, lane = -1.6f, surface = WOOD) {
        capstan(u = -2.5f, out = 0.6f, radius = 2.6f, speed = 1.1f)
    }
    platform(side = 3, u = 2.5f..8f, top = 15.1f, lane = -1.6f, surface = WOOD) {
        capstan(u = 5.2f, out = 0.6f, radius = 2.5f, speed = -1.6f)
    }
    platform(side = 3, u = 8f..12.5f, top = 17.1f, thick = 3f)
    crowsNest(side = 3, u = 0f..2f, top = 14.9f, out = 5.5f)

    // Everything together: boards under an anchor, then a Diver behind steam.
    plank(side = 0, u = -7f..-4.6f, top = 17.3f, depth = 2f, out = 0.5f)
    plank(side = 0, u = -4.1f..-1.7f, top = 17.4f, depth = 2f, out = 0.5f) { anchor(u = -2.9f, period = 3.2f) }
    platform(side = 0, u = -1.2f..6f, top = 17.6f) {
        steam(u = 0.8f)
        diver(u = 3.8f)
    }
    platform(side = 0, u = 6f..12.5f, top = 19.6f, thick = 3f) { checkpoint(u = 10f) }
    extra(side = 0, u = 11f..12.5f, top = 21.8f, depth = 1.5f, out = 1.75f, thick = 2.2f, surface = COPPER) {
        letter(u = 11.75f, out = 1.75f)
    }

    // Bell lift and the last guard below the roof.
    lift(side = 1, u = -5.5f..-2.5f, top = 19.6f, height = 5.6f, period = 9f)
    platform(side = 1, u = -1f..5.5f, top = 25.2f) { diver(u = 3f) }
    plank(side = 1, u = 5.5f..7.5f, top = 25.2f, depth = 2f)
    platform(side = 1, u = 7.5f..12.5f, top = 25.2f)
    platform(side = 2, u = -7.5f..-3.5f, top = 25.2f)
    extra(side = 2, u = -1.5f..0.5f, top = 25.2f, depth = 2f) { letter(u = -0.5f, out = -1.5f) }

    // Roof: up the tower wall itself; the parapet leaves that edge open.
    waypoint(4.3f, ROOF, -6.3f)
    waypoint(3f, ROOF, -2f)
    waypoint(0f, ROOF, 1.8f)
    block(Vec3(-7.5f, ROOF, -7.5f), Vec3(-7f, ROOF + 0.9f, 7.5f))
    block(Vec3(7f, ROOF, -7.5f), Vec3(7.5f, ROOF + 0.9f, 7.5f))
    block(Vec3(-7f, ROOF, 7f), Vec3(7f, ROOF + 0.9f, 7.5f))
    harbourmaster(-1f, ROOF, 0.5f, yaw = -0.6f)

    // Belfry: a low step, four posts and a copper canopy over the bell.
    block(Vec3(-1.9f, ROOF, 3f), Vec3(1.9f, ROOF + 0.25f, 6.6f))
    for (x in listOf(-2.4f, 2.4f)) for (z in listOf(2.6f, 6.7f)) {
        block(Vec3(x - 0.2f, ROOF, z - 0.2f), Vec3(x + 0.2f, ROOF + 5f, z + 0.2f), WOOD)
    }
    block(Vec3(-2.8f, ROOF + 5f, 2.2f), Vec3(2.8f, ROOF + 5.5f, 7f), COPPER)
    goal(0f, ROOF + 0.25f, 4.8f)
}
