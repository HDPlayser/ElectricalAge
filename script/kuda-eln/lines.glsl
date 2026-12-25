// ELN uploads three vec4s per line to the composite program at 20 Hz.
uniform int elnLineCount;
uniform vec4 elnLines[48];
uniform vec4 elnDepths[256];

vec3 elnBlockLight(vec3 original, vec3 viewPoint, float blockLevel) {
    if (elnLineCount == 0 || blockLevel < 0.075) return original;
    vec3 relative = (gbufferModelViewInverse * vec4(viewPoint, 1.0)).xyz;
    if (dot(relative, relative) > 9216.0) return original;
    vec3 sum = vec3(0.0);
    float weights = 0.0;
    float coverage = 0.0;
    for (int i = 0; i < elnLineCount; ++i) {
        int j = i * 3;
        vec4 lineData = elnLines[j];
        vec4 emission = elnLines[j + 1];
        vec3 limits = elnLines[j + 2].xyz;
        vec3 d = (lineData.xyz - cameraPosition) - relative;
        if (d.y < -5.0 || d.y > min(limits.y + 0.2, limits.z + 1.2)) continue;

        // Squared distance to a finite segment, constant over its entire length.
        vec2 delta = abs(lineData.w > 0.0 ? d.xz : d.zx);
        delta.x = max(0.0, delta.x - abs(lineData.w));
        // A diffuser spreads light into the aisles and across nearby ceiling panels.
        float spread = limits.x > 3.0 ? 2.5 : 0.0;
        float radius = min(24.0, limits.x + spread + max(d.y, 0.0) * emission.w);
        float r2 = dot(delta, delta) / (radius * radius);
        if (r2 >= 1.0) continue;
        float floorDepth = limits.z;
        if (elnLines[j + 2].w > 0.5) {
            float along = lineData.w > 0.0 ? d.x : d.z;
            int cell = int(clamp(abs(lineData.w) - along, 0.0, 2.0 * abs(lineData.w) - 1.0));
            floorDepth = elnDepths[16 * i + cell / 4][cell % 4];
        }
        // The probe samples only the column directly below the tube. Allow one
        // lower step beside that column, not directly beneath a solid floor.
        float stepAllowance = smoothstep(0.5, 1.0, delta.y);
        float beyond = d.y - floorDepth - stepAllowance;
        if (beyond >= 0.2) continue;
        float w = 1.0 - smoothstep(0.08, 1.0, r2);
        w *= 1.0 - smoothstep(-0.2, 0.2, beyond);
        w *= smoothstep(-5.0, -3.0, d.y);
        w *= 1.0 - smoothstep(limits.y * 0.72, limits.y + 0.2, d.y);
        // Above the emitter only recolor existing block light, without adding
        // a second upward beam. KUDA's original red channel carries its intensity.
        float intensity = mix(original.r, 0.46, smoothstep(-0.3, 0.3, d.y));
        sum += emission.rgb * (w * intensity);
        weights += w;
        coverage = max(coverage, w);
    }
    if (weights < 0.0001) return original;
    // Keep dark, occluded regions dark, but suppress the four-block light steps
    // in the bright interior. Overlapping tubes blend without multiplying power.
    float visibility = smoothstep(0.075, 0.56, blockLevel);
    float strength = 1.0 - (1.0 - coverage) * (1.0 - coverage);
    return mix(original, sum / weights, strength * visibility);
}
