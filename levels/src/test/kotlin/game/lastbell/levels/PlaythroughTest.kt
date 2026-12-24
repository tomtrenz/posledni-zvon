package game.lastbell.levels

import game.lastbell.sim.LastBellSim
import game.lastbell.sim.bot.RouteBot
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** A level ships only if the bot can climb from the quay to the bell, tide and hazards included. */
class PlaythroughTest {
    @Test
    fun `bot finishes every level`() {
        for (level in Levels.all) {
            val run = RouteBot(LastBellSim(level)).run()
            println("BOT ${level.id}: success=${run.success} seconds=${run.seconds} deaths=${run.deaths} hits=${run.hitsTaken}")
            assertTrue(run.success) { "${level.id} stuck at ${run.stuckIndex} ${run.stuckPosition}: ${run.reason}" }
        }
    }
}
