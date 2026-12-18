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
    // Stagger impacts within a tick. A narrow crest leads a weaker second wave.
    float delay = fract(dot(drop.rg, vec2(23.7, 41.3)));
    float age = (drop.a * 255.0 - 1.0 + aetRainPartialTick - delay) / 9.0;
    float t = clamp(age, 0.0, 1.0);
    float r = sqrt(d2);
    float radius = 0.012 + t * (0.255 - 0.075 * t);
    float q = (r - radius) / 0.052;
    float a = max(0.0, 1.0 - q * q);
    float b = max(0.0, 1.0 - (q + 1.38) * (q + 1.38));
    float slope = q * a * a + 0.45 * (q + 1.38) * b * b;
    float envelope = min(t * 12.0, 1.0) * (1.0 - t) * (1.0 - 0.65 * t);
    return delta * (slope * envelope / max(r, 0.01));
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
    slope *= 2.25 * aetRainOrigin.w * fade;
    return normalize(n + worldToView * vec3(slope.x, 0.0, slope.y));
}

// Let the slope facing the sky pick up more reflected light even on overcast days.
float aetRainGlint(vec3 tilt, vec3 viewDirection) {
    return clamp(0.85 * length(tilt) + 1.1 * dot(tilt, viewDirection), 0.0, 0.62);
}
