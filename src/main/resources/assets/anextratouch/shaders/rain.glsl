// AET raindrops. One texel per half block, with the impact offset, block Y and age.
uniform sampler2D aetRainField;
uniform vec4 aetRainOrigin;
uniform float aetRainPartialTick;

vec2 aetRainSlope(vec2 cell, vec2 local, float level) {
    vec4 drop = texture2D(aetRainField, (cell + 0.5) / 48.0);
    if (drop.a == 0.0 || abs(level - (drop.b * 255.0 + 0.83)) > 0.55) return vec2(0.0);
    vec2 delta = (local - (drop.rg * 255.0 + 0.5) / 256.0) * 0.5;
    float d2 = dot(delta, delta);
    if (d2 > 0.0625) return vec2(0.0);
    // Derive timing and size from the stored hit so they stay fixed when the field scrolls.
    float delay = fract(dot(drop.rg, vec2(23.7, 41.3)));
    float size = 0.78 + 0.22 * fract(dot(drop.rg, vec2(37.1, 17.7)));
    float t = clamp((drop.a * 255.0 - 1.0 + aetRainPartialTick - delay) / 9.0, 0.0, 1.0);
    float r = sqrt(d2);
    // Let a thin wave leave the impact quickly. Even the largest ring fits in 0.25 blocks.
    float radius = size * (0.016 + t * (0.34 - 0.136 * t));
    float q = (r - radius) * 40.0;
    float tail = q + 2.15;
    float a = max(0.0, 1.0 - q * q);
    float b = max(0.0, 1.0 - tail * tail);
    float slope = q * a * a + 0.32 * tail * b * b;
    float envelope = min(t * 16.0, 1.0) * (1.0 - t) * (1.0 - 0.65 * t);
    return delta * (size * slope * envelope / max(r, 0.01));
}

vec3 aetRainNormal(vec3 n, vec3 geometricNormal, vec3 position, mat3 viewToWorld, mat3 worldToView) {
    if (aetRainOrigin.w <= 0.0 || (viewToWorld * geometricNormal).y < 0.7) return n;
    vec3 p = position - aetRainOrigin.xyz;
    vec2 grid = p.xz * 2.0;
    if (max(abs(grid.x - 24.0), abs(grid.y - 24.0)) >= 23.0) return n;
    float fade = 1.0 - smoothstep(5.0, 11.0, length(position));
    if (fade <= 0.0) return n;
    // Each ring fits within half a cell radius, so only the nearest four cells can reach us.
    vec2 cell = floor(grid - 0.5);
    vec2 offset = grid - cell;
    vec2 dx = vec2(1.0, 0.0);
    vec2 slope = aetRainSlope(cell, offset, p.y)
               + aetRainSlope(cell + dx, offset - dx, p.y)
               + aetRainSlope(cell + dx.yx, offset - dx.yx, p.y)
               + aetRainSlope(cell + 1.0, offset - 1.0, p.y);
    if (dot(slope, slope) < 0.00000001) return n;
    slope *= aetRainOrigin.w * fade;
    // Overlapping drops should not fold the reflection back on itself.
    slope *= inversesqrt(1.0 + 36.0 * dot(slope, slope));
    return normalize(n + worldToView * vec3(slope.x, 0.0, slope.y));
}

// Let the slope facing the sky pick up more reflected light even on overcast days.
float aetRainGlint(vec3 tilt, vec3 viewDirection) {
    return clamp(1.15 * length(tilt) + 1.9 * dot(tilt, viewDirection), 0.0, 0.42);
}
