#version 430 core

// Two dispatches per tick. State stays at full precision. Only the final
// interpolated pair consumed by the water shader needs half precision.
layout(local_size_x = 8, local_size_y = 8) in;
struct Pulse {
    vec4 center; // local x, z, surface height, inverse radius
    vec4 drive;  // direction x, z, shoulder force, total pressure
};
layout(std430, binding = 0) buffer Field {
    float levels[1024];
    Pulse pulses[128];
    vec4 state[]; // height, damped previous height, level, start-of-tick height
};
layout(rgba16f, binding = 0) writeonly uniform image2D outputField;
uniform ivec4 grid; // side, samples per block, pulse count, substep
uniform ivec2 shift;
uniform vec4 physics; // squared Courant number, velocity retention, height decay, step scale

vec4 readCell(ivec2 p, float level) {
    ivec2 q = p + shift;
    if (any(lessThan(q, ivec2(0))) || any(greaterThanEqual(q, ivec2(grid.x)))) return vec4(0.0);
    // A newly placed bank must stop the old wave before the first substep.
    ivec2 column = p / grid.y;
    if (grid.w == 0 && abs(levels[column.y * 32 + column.x] - level) >= 0.25) return vec4(0.0);
    vec4 cell = state[grid.w * grid.x * grid.x + q.y * grid.x + q.x];
    return abs(cell.z - level) < 0.25 ? cell : vec4(0.0);
}

float pressure(vec2 p, float level) {
    float total = 0.0;
    for (int i = 0; i < grid.z; i++) {
        vec4 center = pulses[i].center;
        vec2 d = (p - center.xy) * center.w;
        float u = dot(d, d);
        if (u >= 1.0 || abs(level - center.z) > 0.25) continue;
        vec4 drive = pulses[i].drive;
        float along = dot(d, drive.xy);
        float shoulder = 5.0 * drive.z * (u - 2.0 * along * along);
        float e = 1.0 - u;
        total += e * e * e * (drive.w * (5.0 * u - 1.0) + shoulder);
    }
    return total;
}

void main() {
    ivec2 p = ivec2(gl_GlobalInvocationID.xy);
    int side = grid.x;
    ivec2 blockPos = p / grid.y;
    float level = levels[blockPos.y * 32 + blockPos.x];
    int dst = (1 - grid.w) * side * side + p.y * side + p.x;
    int edge = min(min(p.x, p.y), side - 1 - max(p.x, p.y));
    vec4 outCell = vec4(0.0, 0.0, level, 0.0);
    if (level >= 0.0 && edge > 0) {
        vec4 cell = readCell(p, level);
        float sum = 0.5 * (readCell(p + ivec2(-1, 0), level).x + readCell(p + ivec2(1, 0), level).x
                         + readCell(p + ivec2(0, -1), level).x + readCell(p + ivec2(0, 1), level).x)
                  + 0.25 * (readCell(p + ivec2(-1, -1), level).x + readCell(p + ivec2(1, -1), level).x
                          + readCell(p + ivec2(-1, 1), level).x + readCell(p + ivec2(1, 1), level).x);
        float impulse = pressure((vec2(p) + 0.5) / float(grid.y), level);
        float h = cell.x + (cell.x - cell.y + impulse) * physics.y + physics.x * (sum - 3.0 * cell.x);
        if (edge < 2 * grid.y) h *= pow(0.90 + 0.05 * float(edge) / float(grid.y), physics.w);
        outCell.x = clamp(h, -0.3, 0.3) * physics.z;
        outCell.y = cell.x * physics.z;
        outCell.w = grid.w == 0 ? cell.x : cell.w;
    }
    state[dst] = outCell;
    if (grid.w == 1) {
        imageStore(outputField, p, vec4(outCell.xw, max(0.0, level), float(level >= 0.0)));
    }
}
