package game.lastbell.app

import android.content.Context
import android.view.SurfaceView
import game.lastbell.audio.SynthGameAudio
import game.lastbell.core.GameAudio
import game.lastbell.core.GameRenderer
import game.lastbell.core.GameSim
import game.lastbell.core.LevelSpec
import game.lastbell.levels.Levels
import game.lastbell.render.FilamentGameRenderer
import game.lastbell.sim.LastBellSim

/** The only place that names concrete implementations. Swap a module here. */
internal object Wiring {
    fun firstLevel(): LevelSpec = Levels.all.first()
    fun sim(level: LevelSpec): GameSim = LastBellSim(level)
    fun renderer(context: Context, surface: SurfaceView): GameRenderer = FilamentGameRenderer(context, surface)
    fun audio(context: Context): GameAudio = SynthGameAudio(context)
}
