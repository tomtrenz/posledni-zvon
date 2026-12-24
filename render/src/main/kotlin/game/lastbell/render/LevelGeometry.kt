package game.lastbell.render

import game.lastbell.core.Hazard
import game.lastbell.core.LevelSpec
import game.lastbell.core.Surface
import game.lastbell.core.Vec3
import kotlin.math.abs
import kotlin.math.max

/** A solid that moves or falls and so needs a mesh of its own. */
internal class LooseSolid(val id: Int, val surface: Surface, val mesh: MeshData)

internal class HazardModel(val hazard: Hazard, val mesh: MeshData)

/** Everything a level needs on the GPU, built on a worker thread. Touches no Filament object. */
internal class LevelGeometry(val level: LevelSpec, quality: RenderQuality) {
    val index = SolidIndex(level)
    val fixed: Map<Surface, MeshData>
    val loose: List<LooseSolid>
    val props: MeshData
    val town: MeshData
    val fleet: MeshData
    val sea = Props.sea(quality.waterRings, quality.waterSegments)
    val sky = Props.skyDome()
    val lantern = Props.lantern()
    val lanternPlaces: List<Vec3>
    val letter = Props.letter()
    val hazards: List<HazardModel>
    val bell: MeshData
    val bellPivot: Vec3
    /** What the town and the sea are laid out around. */
    val centerX: Float
    val centerZ: Float

    init {
        val seaLevel = level.tide.startY
        val ledges = LedgeFinder.find(index)
        val builders = Surface.entries.associateWith { MeshBuilder() }
        val painted = MeshBuilder()
        loose = index.solids.filter { it.collapseAfter != null || it.id in index.moving }.map { s ->
            val mesh = MeshBuilder()
            SolidMesher.add(mesh, s, ledges, seaLevel)
            LooseSolid(s.id, s.surface, mesh.build())
        }
        val looseIds = loose.map { it.id }.toSet()
        for (s in index.solids) if (s.id !in looseIds) SolidMesher.add(builders.getValue(s.surface), s, ledges, seaLevel)
        Architecture(level, index, builders.getValue(Surface.STONE), builders.getValue(Surface.WOOD), painted).build()

        hazards = level.hazards.mapNotNull { h ->
            when (h) {
                is Hazard.SwingingAnchor -> HazardModel(h, Props.anchor(h))
                is Hazard.Capstan -> HazardModel(h, Props.capstan(h))
                is Hazard.SteamVent -> { Props.vent(painted, h); null }
            }
        }

        val ceiling = index.solids
            .filter {
                val b = it.box
                abs(level.goal.x - b.center.x) < b.half.x && abs(level.goal.z - b.center.z) < b.half.z &&
                    b.min.y > level.goal.y + 2.5f && b.min.y < level.goal.y + 8f
            }
            .minOfOrNull { it.box.min.y }
        val pivotY = (ceiling ?: (level.goal.y + 4.9f)) - 0.12f
        bellPivot = Vec3(level.goal.x, pivotY, level.goal.z)
        // The rim hangs well above the head of anybody who fights under it.
        bell = Props.bell(max(1.2f, minOf(2.0f, pivotY - level.goal.y - 2.6f)))
        Props.bellFrame(painted, level.goal.x, level.goal.y, level.goal.z, pivotY, ceiling != null)

        lanternPlaces = level.checkpoints.map { lanternPlace(it.position, it.yaw) }
        props = painted.build()
        fixed = builders.filterValues { it.vertexCount > 0 }.mapValues { it.value.build() }

        val tower = index.solids.maxBy { it.box.half.x * it.box.half.y * it.box.half.z }.box.center
        centerX = tower.x
        centerZ = tower.z
        town = Town(centerX, centerZ, seaLevel).build()
        fleet = Town.fleet(centerX, centerZ)
    }

    /** Beside the checkpoint, on the first side that has floor under it and room above. */
    private fun lanternPlace(at: Vec3, yaw: Float): Vec3 {
        val forward = Vec3.fromYaw(yaw)
        val right = Vec3(-forward.z, 0f, forward.x)
        for (distance in floatArrayOf(1.7f, 1.2f, 0.8f)) for (side in floatArrayOf(1f, -1f)) {
            val p = at + right * (distance * side) + forward * 0.5f
            val floor = index.occupied(p.x - 0.1f, p.y - 0.2f, p.z - 0.1f, p.x + 0.1f, p.y - 0.05f, p.z + 0.1f)
            val room = !index.occupied(p.x - 0.2f, p.y + 0.1f, p.z - 0.2f, p.x + 0.2f, p.y + 1.9f, p.z + 0.2f)
            if (floor && room) return p
        }
        return at + right * 0.6f
    }
}
