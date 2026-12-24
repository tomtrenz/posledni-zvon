package game.lastbell.render

/**
 * All particles in one draw. Colours arrive premultiplied: alpha 1 covers, alpha 0 only adds light.
 * The whole part of u chooses the shape, see [ParticleShape].
 */
internal object ParticleShader {
    val fragment = """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            highp vec2 uv = getUV0();
            float shape = floor(uv.x * 0.5);
            vec2 q = vec2(uv.x - shape * 2.0, uv.y) * 2.0 - 1.0;
            float d = length(q);
            float m = 0.0;
            if (shape < 0.5) {                       // puff
                float n = texture(materialParams_noise, q * 0.16 + getColor().rg * 0.7).r;
                m = 1.0 - smoothstep(0.15, 1.0, d + (n - 0.5) * 0.75);
            } else if (shape < 1.5) {                // spark
                m = 1.0 - smoothstep(0.0, 1.0, d);
                m = m * m * m + 1.0 - smoothstep(0.05, 0.35, d);
            } else if (shape < 2.5) {                // star
                float arms = max(0.0, 1.0 - abs(q.x) * abs(q.y) * 60.0) * (1.0 - smoothstep(0.1, 1.0, d));
                m = arms * arms + 1.0 - smoothstep(0.0, 0.30, d);
            } else if (shape < 3.5) {                // ring
                m = smoothstep(0.78, 0.92, d) * (1.0 - smoothstep(0.95, 1.0, d)) + 0.18 * smoothstep(0.2, 0.9, d) * step(d, 0.95);
            } else if (shape < 4.5) {                // splinter
                m = step(abs(q.y), 0.9 - 0.6 * abs(q.x)) * step(abs(q.x), 0.95);
            } else {                                 // drop
                m = (1.0 - smoothstep(0.7, 1.0, d)) * (1.25 - 0.6 * smoothstep(0.0, 0.7, length(q - vec2(-0.3, 0.35))));
            }
            material.baseColor = getColor() * m;
        }
    """.trimIndent()
}

internal enum class ParticleShape { PUFF, SPARK, STAR, RING, SPLINTER, DROP }
