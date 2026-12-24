package game.lastbell.render

/** Props, buildings and characters: colour, roughness and metal come from the vertices. */
internal object PaintedShader {
    val fragment = """
        void material(inout MaterialInputs material) {
            prepareMaterial(material);
            vec4 c = getColor();
            vec2 extra = getUV0();
            float metal = step(1.5, extra.x);
            vec3 color = c.rgb * c.rgb;
            // Tarnish and dust keep large plain areas alive. Characters pass wear 0.
            float height = getUserWorldPosition().y - getMaterialGlobal0().y;
            float wet = (1.0 - smoothstep(0.1, 1.2, height)) * materialParams.wear;
            color *= 1.0 - 0.45 * wet;
            material.baseColor = vec4(mix(color, materialParams.flash.rgb, materialParams.flash.a), 1.0);
            material.roughness = mix(clamp(extra.x - 2.0 * metal, 0.05, 1.0), 0.35, wet);
            material.metallic = metal;
            material.ambientOcclusion = c.a;
            // Sky light along the outline lifts figures off the shaded wall.
            float rim = pow(1.0 - clamp(getNdotV(), 0.0, 1.0), 3.0) * materialParams.rim;
            vec3 glow = color * max(extra.y, 0.0) + materialParams.lamp * max(-extra.y, 0.0);
            glow += ${Palette.horizonSun.glsl} * rim * (0.4 + 0.6 * clamp(getWorldNormalVector().y + 0.4, 0.0, 1.0));
            glow += materialParams.flash.rgb * materialParams.flash.a * 0.8;
            material.emissive = vec4(glow, 0.0);
        }
    """.trimIndent()
}
