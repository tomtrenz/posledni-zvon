package game.lastbell.levels

import game.lastbell.core.LevelSpec

/** Every level in the game, in playing order. Tests validate all of them. */
object Levels {
    val all: List<LevelSpec> = listOf(zvonice)

    fun byId(id: String): LevelSpec? = all.find { it.id == id }
}
