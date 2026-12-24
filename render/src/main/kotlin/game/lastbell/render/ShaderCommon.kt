package game.lastbell.render

/**
 * GLSL shared by several materials.
 *
 * Every material reads two view-wide values, set once per frame by [Atmosphere]:
 * global 0 = (time in seconds, water height, wet storm swell 0..1, unused),
 * global 1 = (bell wave centre x, centre z, radius, strength).
 */
internal object ShaderCommon {
    private val sun = Palette.sunDirection

    /** The painted sky without clouds. [SkyModel] is the same function on the CPU. */
    val sky = """
        const vec3 SUN = vec3(${sun[0]}, ${sun[1]}, ${sun[2]});
        const vec3 SUNSET = vec3(${SkyModel.sunset[0]}, ${SkyModel.sunset[1]}, ${SkyModel.sunset[2]});

        vec3 skyGradient(vec3 d) {
            float toSun = dot(normalize(d.xz + vec2(1e-4)), normalize(SUN.xz)) * 0.5 + 0.5;
            float up = d.y;
            vec3 horizon = mix(${Palette.horizonAway.glsl}, ${Palette.horizonSun.glsl}, toSun * toSun);
            vec3 c = mix(horizon, ${Palette.skyMid.glsl}, smoothstep(0.0, 0.34, up));
            c = mix(c, ${Palette.skyTop.glsl}, smoothstep(0.16, 0.80, up));
            float s = max(dot(d, SUNSET), 0.0);
            c += ${Palette.sunGlow.glsl} * (0.30 * pow(s, 7.0) + 0.55 * pow(s, 60.0));
            return mix(c, ${(Palette.seaDeep * 1.6f).glsl}, 1.0 - smoothstep(-0.22, 0.0, up));
        }
    """.trimIndent()

    /** Height and slope of the sea. Also used by the vertex shader, so both agree. */
    val waves = """
        // Returns (height, slope x, slope z).
        highp vec3 seaWaves(highp vec2 p, highp float t, float swell) {
            highp vec3 w = vec3(0.0);
            highp vec4 dx = vec4(0.31, -0.17, 0.62, -0.85);
            highp vec4 dz = vec4(0.12, 0.41, -0.48, -0.30);
            highp vec4 speed = vec4(0.80, 1.02, 1.55, 1.80);
            highp vec4 amp = vec4(0.17, 0.12, 0.050, 0.035) * (0.7 + 0.6 * swell);
            highp vec4 a = dx * p.x + dz * p.y + speed * t;
            highp vec4 c = cos(a) * amp;
            w.x = dot(sin(a), amp);
            w.y = dot(c, dx);
            w.z = dot(c, dz);
            return w;
        }
    """.trimIndent()
}
