package game.lastbell.render

/** Everything that trades looks for speed. Add a field here rather than a check elsewhere. */
enum class RenderQuality(
    /** Longest allowed picture height in pixels; the display scales the rest up. */
    val maxHeight: Int,
    val shadowMapSize: Int,
    val shadowCascades: Int,
    val bloom: Boolean,
    val bloomResolution: Int,
    val msaa: Int,
    val fxaa: Boolean,
    val dynamicResolution: Boolean,
    val ambientOcclusion: Boolean,
    /** One warm lamp at the active checkpoint. */
    val lampLight: Boolean,
    val particles: Int,
    val waterRings: Int,
    val waterSegments: Int,
) {
    LOW(540, 1024, 1, false, 256, 1, false, false, false, false, 160, 30, 48),
    MEDIUM(900, 1536, 1, true, 256, 1, true, true, false, true, 288, 44, 64),
    HIGH(1440, 2048, 2, true, 384, 4, true, true, true, true, 420, 60, 96),
}
