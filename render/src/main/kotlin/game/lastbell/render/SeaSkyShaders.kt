package game.lastbell.render

internal object SkyShader {
    val fragment = """
        ${ShaderCommon.sky}

        // Clouds are flat layers seen from below, so they bunch up towards the horizon.
        float cloud(highp vec2 p) {
            return textureLod(materialParams_noise, p, 0.0).r * 0.62
                + textureLod(materialParams_noise, p * 2.7 + 0.31, 0.0).r * 0.27
                + textureLod(materialParams_noise, p * 6.1 + 0.77, 0.0).g * 0.11;
        }

        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            highp vec3 d = normalize(-getWorldViewVector());
            highp float t = getMaterialGlobal0().x;
            vec3 color = skyGradient(d);
            float s = max(dot(d, SUNSET), 0.0);
            float up = max(d.y, 0.0);
            vec2 toSun = normalize(SUN.xz);

            // Thin, high streaks.
            highp vec2 high = d.xz / (up + 0.16);
            highp vec2 hp = vec2(dot(high, toSun) * 0.050, dot(high, vec2(-toSun.y, toSun.x)) * 0.17);
            float veil = smoothstep(0.50, 0.86, cloud(hp + vec2(t * 0.0006, 0.0)));
            vec3 veilColor = mix(${(Palette.skyMid * 1.5f).glsl}, ${Palette.cloudLit.glsl}, 0.20 + 0.55 * pow(s, 3.0));
            color = mix(color, veilColor, veil * 0.55 * smoothstep(0.02, 0.18, d.y));

            // The storm moving off: heavy banks, lit from below on the side facing the sun.
            highp vec2 low = d.xz / (up + 0.10) * 0.060 + vec2(t * 0.0011, t * 0.0004);
            float body = cloud(low);
            float ahead = cloud(low + toSun * 0.020);
            float cover = mix(0.60, 0.45, smoothstep(-0.2, 0.9, -dot(d.xz, toSun)));
            float bank = smoothstep(cover, cover + 0.17, body) * smoothstep(-0.01, 0.10, d.y);
            float lit = clamp(0.38 + (body - ahead) * 5.0, 0.0, 1.0);
            float warm = 0.16 + 0.84 * pow(s, 2.2);
            vec3 bankColor = mix(${Palette.cloudShade.glsl}, ${Palette.cloudLit.glsl}, lit * warm);
            bankColor = mix(bankColor, skyGradient(d), 0.35 * (1.0 - smoothstep(0.02, 0.22, d.y)));
            color = mix(color, bankColor, bank * 0.92);

            // The sun itself, dimmed where a bank crosses it.
            float disc = smoothstep(0.99925, 0.99955, dot(d, SUNSET));
            color += ${Palette.sunGlow.glsl} * disc * 7.0 * (1.0 - 0.85 * bank);
            material.baseColor = vec4(color, 1.0);
        }
    """.trimIndent()
}

internal object SeaShader {
    /** Boxes that stand in the water, as centre x, centre z, half x, half z. */
    const val FOAM_BOXES = 8

    val vertex = """
        ${ShaderCommon.waves}

        void materialVertex(inout MaterialVertexInputs material) {
            highp vec3 p = mulMat4x4Float3(getUserWorldFromWorldMatrix(), material.worldPosition.xyz).xyz;
            highp vec4 g = getMaterialGlobal0();
            float calm = 1.0 - smoothstep(60.0, 190.0, length(getPosition().xz));
            material.worldPosition.y += seaWaves(p.xz, g.x, g.z).x * calm;
        }
    """.trimIndent()

    val fragment = """
        ${ShaderCommon.sky}
        ${ShaderCommon.waves}

        vec4 noiseAt(highp vec2 p) { return texture(materialParams_noise, p); }

        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            highp vec3 p = getUserWorldPosition();
            highp vec4 g = getMaterialGlobal0();
            highp float t = g.x;
            vec3 view = getWorldViewVector();
            highp float far = length(getWorldPosition() - getWorldCameraPosition());

            highp vec3 w = seaWaves(p.xz, t, g.z);
            vec2 r1 = noiseAt(p.xz * 0.090 + vec2(t * 0.021, t * 0.013)).ba - 0.5;
            vec2 r2 = noiseAt(p.zx * 0.031 - vec2(t * 0.009, t * 0.012)).ab - 0.5;
            vec2 r3 = noiseAt(p.xz * 0.310 + vec2(-t * 0.040, t * 0.050)).ba - 0.5;
            float near = 1.0 / (1.0 + far * 0.018);
            vec2 slope = vec2(w.y, w.z) + (r1 * 0.75 + r2 * 0.65 + r3 * 0.40 * near) * (0.35 + 0.65 * near);
            vec3 n = normalize(vec3(-slope.x, 1.0, -slope.y));

            float facing = max(dot(n, view), 0.0);
            float fresnel = 0.02 + 0.98 * pow(1.0 - facing, 5.0);
            fresnel *= mix(1.0, 0.72, smoothstep(20.0, 160.0, far)); // rough water far away mirrors less
            vec3 r = reflect(-view, n);
            r.y = abs(r.y);
            vec3 mirror = skyGradient(normalize(r));

            float lift = clamp(0.5 + w.x * 1.4, 0.0, 1.0);
            vec3 body = mix(${Palette.seaDeep.glsl}, ${Palette.seaShallow.glsl}, 0.15 + 0.50 * lift * lift);
            // Low sun shining through the crests.
            float through = pow(max(dot(-view, SUNSET), 0.0), 3.0) * lift * lift;
            body += ${Palette.seaShallow.glsl} * through * 1.6;
            vec3 color = mix(body, mirror, fresnel);

            float glint = max(dot(r, SUNSET), 0.0);
            color += ${Palette.sunGlow.glsl} * (pow(glint, 260.0) * 9.0 + pow(glint, 24.0) * 0.28);

            // Foam: a ragged collar round everything that stands in the water, plus rings moving out.
            float rough = noiseAt(p.xz * 0.23 + vec2(t * 0.02, -t * 0.015)).r;
            float lace = noiseAt(p.xz * 0.52 - vec2(t * 0.03, t * 0.02)).g;
            float shore = 1000.0;
            for (int i = 0; i < $FOAM_BOXES; i++) {
                highp vec4 box = materialParams.foam[i];
                highp vec2 q = abs(p.xz - box.xy) - box.zw;
                shore = min(shore, length(max(q, vec2(0.0))) + min(max(q.x, q.y), 0.0));
            }
            float wash = 0.5 + 0.5 * sin(t * 1.1 + rough * 5.0);
            float collar = 1.0 - smoothstep(0.10, 0.75 + 0.45 * wash, shore + (rough - 0.5) * 0.9);
            float band = smoothstep(0.55, 0.95, sin(shore * 3.4 - t * 1.7 + rough * 4.0))
                * (1.0 - smoothstep(0.8, 4.2, shore)) * step(0.0, shore);
            float cap = smoothstep(0.17, 0.33, w.x + (rough - 0.5) * 0.35) * near * 0.55;
            // The wave that the bell sends across the bay.
            highp vec4 bell = getMaterialGlobal1();
            float ring = length(p.xz - bell.xy) - bell.z;
            // Steep in front, trailing off behind, torn up by the same noise as the foam.
            float toll = bell.w * (ring > 0.0 ? exp(-ring * ring * 1.6) : exp(ring * 0.42));
            float foam = clamp(collar + (band * 0.7 + cap) * smoothstep(0.35, 0.65, lace)
                + toll * smoothstep(0.30, 0.70, lace + 0.25 * toll), 0.0, 1.0);
            foam *= 0.25 + 0.75 * smoothstep(0.28, 0.62, lace + collar * 0.16);
            vec3 foamLight = ${Palette.foam.glsl} * (0.42 + 0.30 * skyGradient(vec3(SUNSET.x, 0.3, SUNSET.z)));
            color = mix(color, foamLight, foam);
            color += ${Palette.sunGlow.glsl} * toll * 0.22;

            float alpha = clamp(mix(0.86, 1.0, fresnel * 2.0) + foam + smoothstep(15.0, 60.0, far), 0.0, 1.0);
            material.baseColor = vec4(color * alpha, alpha);
        }
    """.trimIndent()
}
