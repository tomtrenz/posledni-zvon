package game.lastbell.render

import game.lastbell.core.Surface

/**
 * How one [Surface] looks. [glsl] defines `void look(inout Look s)`.
 *
 * To add a surface: add the enum value in :core, write its `look` here and list it in [of].
 *
 * Available in `look`: s.p (metres, fixed to the solid), s.n (face normal), s.u and s.v (axes along
 * the face), s.uv (metres along those axes), s.top (1 on upward faces), s.mark and s.dir (vertex
 * numbers), s.height (metres above the sea). It fills s.color, s.rough, s.metal and s.bump, the last
 * being how far the normal leans along u and v.
 */
internal class SurfaceStyle(val name: String, val glsl: String) {
    val fragment: String get() = listOf(SHARED, glsl.trimIndent(), MAIN).joinToString("\n")

    companion object {
        fun of(surface: Surface): SurfaceStyle = when (surface) {
            Surface.STONE -> STONE
            Surface.WOOD -> WOOD
            Surface.COPPER -> COPPER
            Surface.PLASTER -> PLASTER
        }

        val vertex = """
            void materialVertex(inout MaterialVertexInputs material) {
                material.objectPosition = getPosition();
            }
        """.trimIndent()

        private val SHARED = """
            struct Look {
                highp vec3 p; vec3 n; vec3 u; vec3 v; highp vec2 uv;
                float top; float mark; float dir; float height;
                vec3 color; float rough; float metal; vec2 bump;
            };

            vec4 noiseAt(highp vec2 p) { return texture(materialParams_noise, p); }

            // One stable random value per cell; ignores mip levels to avoid seams between cells.
            vec4 cellNoise(highp vec2 cell) {
                return textureLod(materialParams_noise, (cell + 0.5) * vec2(0.3717, 0.6131), 0.0);
            }

            // Courses of blocks. Returns distance to the joint; gives the cell and the lean of its edge.
            float courses(highp vec2 uv, vec2 size, out highp vec2 cell, out vec2 lean) {
                highp float row = floor(uv.y / size.y);
                highp float x = uv.x / size.x + fract(row * 0.5) + 0.23 * fract(row * 0.37);
                cell = vec2(floor(x), row);
                vec2 f = vec2(fract(x), fract(uv.y / size.y)) - 0.5;
                vec2 d = (0.5 - abs(f)) * size;
                lean = sign(f) * (1.0 - smoothstep(0.0, 0.055, d));
                return min(d.x, d.y);
            }

            // 1 in the joint, fading out before it could shimmer.
            float joint(float d, float width) {
                float w = fwidth(d);
                return (1.0 - smoothstep(width, width + 0.012 + w, d)) / (1.0 + 900.0 * w * w);
            }
        """.trimIndent()

        private val MAIN = """
            void material(inout MaterialInputs material) {
                Look s;
                s.p = variable_objectPosition.xyz;
                s.n = getWorldGeometricNormalVector();
                vec3 a = abs(s.n);
                if (a.y > 0.7) { s.u = vec3(1.0, 0.0, 0.0); s.v = vec3(0.0, 0.0, 1.0); }
                else if (a.x > a.z) { s.u = vec3(0.0, 0.0, 1.0); s.v = vec3(0.0, 1.0, 0.0); }
                else { s.u = vec3(1.0, 0.0, 0.0); s.v = vec3(0.0, 1.0, 0.0); }
                s.uv = vec2(dot(s.p, s.u), dot(s.p, s.v));
                s.top = smoothstep(0.55, 0.85, s.n.y);
                s.mark = getUV0().x;
                s.dir = getUV0().y;
                s.height = getUserWorldPosition().y - getMaterialGlobal0().y;
                s.color = vec3(0.5); s.rough = 0.85; s.metal = 0.0; s.bump = vec2(0.0);

                vec4 stain = noiseAt(s.uv * 0.07);
                look(s);

                vec4 vertexColor = getColor();
                s.color *= vertexColor.rgb * vertexColor.rgb;

                // The sea darkens, polishes and greens whatever it has just let go of.
                float line = s.height + (stain.r - 0.5) * 0.9;
                float wet = 1.0 - smoothstep(0.15, 1.5, line);
                float weed = (1.0 - smoothstep(0.0, 0.55, line)) * (0.35 + 0.65 * stain.g);
                s.color = mix(s.color, ${Palette.algae.glsl}, weed * 0.7);
                s.color *= 1.0 - 0.5 * wet;
                s.rough = mix(s.rough, 0.32, wet);

                float coral = step(0.75, s.mark);
                if (coral > 0.5) {
                    vec4 chip = noiseAt(vec2(s.p.x + s.p.z, s.p.y * 1.7) * 0.9);
                    float worn = smoothstep(0.76, 0.86, chip.g);
                    s.color = mix(${Palette.coral.glsl}, s.color * 0.8, worn);
                    s.rough = 0.45;
                    s.metal = 0.0;
                    s.bump = vec2(0.0);
                    coral *= 1.0 - worn;
                }

                vec3 leaning = normalize(s.n + s.u * s.bump.x + s.v * s.bump.y);
                material.normal = normalize(leaning * getWorldTangentFrame());
                prepareMaterial(material);
                material.baseColor = vec4(s.color, 1.0);
                material.roughness = s.rough;
                material.metallic = s.metal;
                material.ambientOcclusion = vertexColor.a;
                // The trim keeps a little light of its own: a ledge must read in the tower's shadow.
                material.emissive = vec4(${Palette.coral.glsl} * coral * 0.16, 0.0);
            }
        """.trimIndent()

        private val STONE = SurfaceStyle("stone", """
            void look(inout Look s) {
                highp vec2 cell; vec2 lean;
                vec2 size = mix(vec2(0.95, 0.46), vec2(1.15, 0.90), s.top);
                float d = courses(s.uv, size, cell, lean);
                vec4 block = cellNoise(cell);
                vec4 grain = noiseAt(s.uv * 0.45);
                vec4 broad = noiseAt(s.uv * 0.055);
                float gap = joint(d, 0.012);
                vec3 side = mix(${Palette.stoneDark.glsl}, ${Palette.stoneLight.glsl},
                    clamp(0.15 + 0.55 * block.r + 0.35 * grain.g, 0.0, 1.0));
                // Rain streaks run down from every ledge.
                float streak = noiseAt(vec2(s.uv.x * 0.6, s.uv.y * 0.05)).r;
                side *= 0.80 + 0.32 * smoothstep(0.25, 0.75, streak);
                vec3 upper = ${Palette.stoneTop.glsl} * (0.80 + 0.16 * block.r + 0.16 * grain.g);
                s.color = mix(side, upper, s.top) * (0.86 + 0.28 * broad.r);
                s.color = mix(s.color, ${Palette.mortar.glsl} * mix(0.8, 1.5, s.top), gap * 0.8);
                s.rough = 0.92 - 0.14 * block.g;
                s.bump = lean * mix(0.42, 0.20, s.top) + (grain.ba - 0.5) * 0.35;
            }
        """)

        private val WOOD = SurfaceStyle("wood", """
            void look(inout Look s) {
                // Grain runs along x or z; on the sides of posts it runs upwards.
                bool alongZ = s.dir > 0.5 && s.dir < 1.5;
                bool upright = s.dir > 1.5;
                highp float across = alongZ ? s.p.x : s.p.z;
                highp float along = alongZ ? s.p.z : s.p.x;
                if (upright) { across = s.p.x + s.p.z; along = s.p.y; }
                else if (s.top < 0.5) { across += s.p.y; }
                highp float board = floor(across / 0.27);
                vec4 tone = cellNoise(vec2(board, 3.0));
                highp vec2 g = vec2(along * 0.16 + tone.r * 3.0, across * 1.9);
                vec4 grain = noiseAt(g);
                vec4 fine = noiseAt(g * vec2(2.0, 3.0));
                float ring = smoothstep(0.32, 0.72, grain.g) * 0.7 + 0.3 * fine.g;
                vec3 side = mix(${Palette.woodDark.glsl}, ${Palette.woodLight.glsl}, ring);
                vec3 upper = mix(${Palette.woodLight.glsl}, ${Palette.woodTop.glsl}, ring);
                s.color = mix(side, upper, s.top) * (0.78 + 0.44 * tone.g);
                s.rough = 0.80 - 0.12 * ring;
                float slope = (grain.a - 0.5) * 0.6;
                s.bump = alongZ ? vec2(slope, 0.0) : vec2(0.0, slope);
                if (s.mark > 0.1 && s.mark < 0.25) {
                    float f = abs(fract(across / 0.27) - 0.5);
                    s.color *= 1.0 - 0.75 * smoothstep(0.455, 0.49, f);
                }
                if (s.mark > 0.3 && s.mark < 0.6) {
                    // Rotten boards: bleached, with long dark splits.
                    float split = abs(noiseAt(vec2(along * 0.30, across * 0.8) + tone.rg).r - 0.5);
                    s.color = mix(s.color, vec3(0.42, 0.38, 0.33), 0.45);
                    s.color *= mix(0.16, 1.0, smoothstep(0.006, 0.035, split));
                    s.rough = 0.95;
                }
            }
        """)

        private val COPPER = SurfaceStyle("copper", """
            void look(inout Look s) {
                highp vec2 cell; vec2 lean;
                float d = courses(s.uv, vec2(1.25, 0.95), cell, lean);
                vec4 plate = cellNoise(cell + 17.0);
                vec4 broad = noiseAt(s.uv * 0.16);
                vec4 grain = noiseAt(s.uv * 0.8);
                // Verdigris gathers in the seams and where rain runs.
                float run = noiseAt(vec2(s.uv.x * 0.9, s.uv.y * 0.08)).r;
                float green = broad.r * 0.75 + grain.g * 0.30 + (1.0 - smoothstep(0.0, 0.16, d)) * 0.35
                    + mix(run * 0.45, 0.10, s.top) + plate.r * 0.18;
                green = smoothstep(0.58, 0.92, green);
                vec3 metal = ${Palette.copper.glsl} * (0.72 + 0.4 * plate.g);
                vec3 crust = ${Palette.verdigris.glsl} * (0.72 + 0.45 * grain.g);
                s.color = mix(metal, crust, green);
                s.metal = 1.0 - green;
                s.rough = mix(0.36 + 0.2 * grain.r, 0.86, green);
                s.color *= 1.0 - 0.55 * joint(d, 0.010);
                // Rivets along the seams.
                vec2 r = abs(fract(s.uv / vec2(0.3125, 0.95) + vec2(0.5, 0.09)) - 0.5) * vec2(0.3125, 0.95);
                float rivet = 1.0 - smoothstep(0.016, 0.028, length(r));
                s.color = mix(s.color, metal * 1.25, rivet * 0.7);
                s.bump = lean * 0.22 + (grain.ba - 0.5) * 0.25;
            }
        """)

        private val PLASTER = SurfaceStyle("plaster", """
            void look(inout Look s) {
                vec4 broad = noiseAt(s.uv * 0.045);
                vec4 mid = noiseAt(s.uv * 0.21 + 0.37);
                vec4 grain = noiseAt(s.uv * 0.9);
                float streak = noiseAt(vec2(s.uv.x * 0.42, s.uv.y * 0.035)).r;
                vec3 coat = mix(${Palette.plasterDark.glsl}, ${Palette.plasterLight.glsl},
                    clamp(0.10 + 0.65 * broad.r + 0.30 * mid.r, 0.0, 1.0));
                coat *= 0.78 + 0.34 * smoothstep(0.2, 0.8, streak);
                // Where the plaster has come away the courses underneath show.
                float bare = broad.r * 0.62 + mid.r * 0.38 + 0.03 * grain.g;
                float gone = (1.0 - smoothstep(0.335, 0.350, bare)) * (1.0 - s.top);
                float rim = smoothstep(0.335, 0.352, bare) * (1.0 - smoothstep(0.352, 0.385, bare));
                highp vec2 cell; vec2 lean;
                float d = courses(s.uv, vec2(0.78, 0.36), cell, lean);
                vec4 block = cellNoise(cell);
                vec3 wall = mix(${Palette.stoneDark.glsl}, ${Palette.stoneLight.glsl}, block.r) * 0.80;
                wall = mix(wall, ${Palette.mortar.glsl}, joint(d, 0.014) * 0.8);
                s.color = mix(coat, wall, gone) * (1.0 + 0.22 * rim * (1.0 - s.top));
                vec3 upper = ${Palette.stoneTop.glsl} * (0.78 + 0.30 * mid.r);
                s.color = mix(s.color, upper, s.top);
                s.rough = 0.93;
                s.bump = mix((mid.ba - 0.5) * 0.30 + (grain.ba - 0.5) * 0.12, lean * 0.4, gone);
            }
        """)
    }
}
