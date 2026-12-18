package industries.angelic.anextratouch.handlers.client.effects.water;

import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Bounded, world-aligned height field. All distances are in blocks, time in seconds. Steps only the region that
 * moves, and uploads only the texels that changed.
 */
public final class RippleField extends WakeField {

    // Below this, a cell no longer keeps the stepped region around it.
    private static final float STILL = 0.000001F;
    private float[] height;
    private float[] previous;
    private float[] next;
    private float[] tickPrevious;
    private float[] surface;
    private final float[] scratch;
    private final float[] bankDamping;
    private float energy;
    // Cells that moved in the last step, cells changed this tick, and texels changed since the last upload.
    private final int[] active = new int[4];
    private final int[] tickChanged = new int[4];
    private final int[] dirty = new int[4];

    /** Resolution is an integer density, not a preset index. Whole cells keep block scrolling exact. */
    public RippleField(int density, int x, int z) {
        super(density, x, z);
        height = new float[size * size];
        previous = new float[size * size];
        next = new float[size * size];
        tickPrevious = new float[size * size];
        surface = new float[size * size];
        Arrays.fill(surface, -1);
        scratch = new float[size * size];
        bankDamping = new float[2 * samplesPerBlock];
        for (int edge = 0; edge < bankDamping.length; edge++) {
            bankDamping[edge] = (float) Math.pow(0.90F + 0.10F * edge / (2.0F * samplesPerBlock), STEP_SCALE);
        }
        clear(active);
        clear(tickChanged);
        include(dirty, 0, 0, size - 1, size - 1);
    }

    @Override
    public void moveTo(int x, int z) {
        int dx = (x - originX) * samplesPerBlock;
        int dz = (z - originZ) * samplesPerBlock;
        if (dx == 0 && dz == 0) return;
        shift(height, dx, dz, 0);
        shift(previous, dx, dz, 0);
        shift(tickPrevious, dx, dz, 0);
        shift(surface, dx, dz, -1);
        originX = x;
        originZ = z;
        shiftBox(active, dx, dz);
        if (isEmpty(active)) energy = 0;
        shiftBox(tickChanged, dx, dz);
        include(dirty, 0, 0, size - 1, size - 1);
    }

    private void shiftBox(int[] box, int dx, int dz) {
        if (isEmpty(box)) return;
        int minX = Math.max(0, box[0] - dx), minZ = Math.max(0, box[1] - dz);
        int maxX = Math.min(size - 1, box[2] - dx), maxZ = Math.min(size - 1, box[3] - dz);
        clear(box);
        if (minX <= maxX && minZ <= maxZ) include(box, minX, minZ, maxX, maxZ);
    }

    private void shift(float[] data, int dx, int dz, float empty) {
        Arrays.fill(scratch, empty);
        if (Math.abs(dx) < size && Math.abs(dz) < size) {
            int start = Math.max(0, -dx), end = Math.min(size, size - dx);
            for (int z = Math.max(0, -dz); z < Math.min(size, size - dz); z++) {
                System.arraycopy(data, (z + dz) * size + start + dx, scratch, z * size + start, end - start);
            }
        }
        System.arraycopy(scratch, 0, data, 0, data.length);
    }

    @Override
    public void setWater(int blockX, int blockZ, float y) {
        int x0 = (blockX - originX) * samplesPerBlock;
        int z0 = (blockZ - originZ) * samplesPerBlock;
        if (x0 < 0 || z0 < 0 || x0 >= size || z0 >= size) return;
        if (surface[z0 * size + x0] == y) return;
        for (int z = z0; z < z0 + samplesPerBlock; z++) {
            for (int x = x0; x < x0 + samplesPerBlock; x++) {
                int i = z * size + x;
                if (Math.abs(surface[i] - y) > 0.25F) height[i] = previous[i] = tickPrevious[i] = 0;
                surface[i] = y;
            }
        }
        include(dirty, x0, z0, x0 + samplesPerBlock - 1, z0 + samplesPerBlock - 1);
    }

    @Override
    public float waterAt(int blockX, int blockZ) {
        int x = (blockX - originX) * samplesPerBlock;
        int z = (blockZ - originZ) * samplesPerBlock;
        return x < 0 || z < 0 || x >= size || z >= size ? -1 : surface[z * size + x];
    }

    @Override
    public void beginTick() {
        // The previous-tick channel only changes where the last tick stepped.
        if (isEmpty(tickChanged)) return;
        for (int z = tickChanged[1]; z <= tickChanged[3]; z++) {
            int row = z * size;
            System.arraycopy(
                height,
                row + tickChanged[0],
                tickPrevious,
                row + tickChanged[0],
                tickChanged[2] - tickChanged[0] + 1);
        }
        include(dirty, tickChanged[0], tickChanged[1], tickChanged[2], tickChanged[3]);
        clear(tickChanged);
    }

    @Override
    void applyPulse(float x0, float z0, float y, float extent, float inverse, float forwardX, float forwardZ,
        float bias, float push, float pulse) {
        int minX = Math.max(1, (int) ((x0 - extent) * samplesPerBlock));
        int maxX = Math.min(size - 2, (int) ((x0 + extent) * samplesPerBlock));
        int minZ = Math.max(1, (int) ((z0 - extent) * samplesPerBlock));
        int maxZ = Math.min(size - 2, (int) ((z0 + extent) * samplesPerBlock));
        if (minX > maxX || minZ > maxZ) return;
        include(active, minX, minZ, maxX, maxZ);
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                int i = z * size + x;
                if (surface[i] < 0 || Math.abs(surface[i] - y) > 0.25F) continue;
                float dx = (x + 0.5F) / samplesPerBlock - x0;
                float dz = (z + 0.5F) / samplesPerBlock - z0;
                dx *= inverse;
                dz *= inverse;
                float u = dx * dx + dz * dz;
                if (u >= 1) continue;
                // (5u - 1)(1 - u)^3 integrates to zero over the disc. The displaced rim
                // balances the trough. Speed shifts pressure to the shoulders of the hull
                // without adding volume, producing two diverging crests behind a boat.
                float along = dx * forwardX + dz * forwardZ;
                float shoulder = 5 * bias * (u - 2 * along * along);
                float envelope = (1 - u) * (1 - u) * (1 - u);
                float impulse = envelope * ((push + pulse) * (5 * u - 1) + push * shoulder);
                previous[i] -= impulse;
                energy = Math.max(energy, Math.abs(impulse));
            }
        }
    }

    @Override
    public void advance() {
        if (isActive()) {
            for (int i = 0; i < STEPS_PER_TICK; i++) step();
        }
    }

    public void step() {
        if (isEmpty(active)) {
            energy = 0;
            return;
        }
        // Waves move less than a cell per step, so one cell around the moving region covers them.
        int minX = Math.max(1, active[0] - 1), minZ = Math.max(1, active[1] - 1);
        int maxX = Math.min(size - 2, active[2] + 1), maxZ = Math.min(size - 2, active[3] + 1);
        clear(active);
        float c2 = WAVE_SPEED * STEP * samplesPerBlock;
        c2 *= c2;
        float max = 0;
        Arrays.fill(next, 0);
        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                int i = z * size + x;
                if (surface[i] < 0) continue;
                float h = height[i];
                float sum = 0.5F
                    * (neighbor(i, i - 1) + neighbor(i, i + 1) + neighbor(i, i - size) + neighbor(i, i + size))
                    + 0.25F * (neighbor(i, i - size - 1) + neighbor(i, i - size + 1)
                        + neighbor(i, i + size - 1)
                        + neighbor(i, i + size + 1));
                // A nine-point Laplacian avoids strongly square wavefronts. Damping acts on velocity.
                float value = h + (h - previous[i]) * VELOCITY_KEEP + c2 * (sum - 3 * h);
                int edge = Math.min(Math.min(x, z), Math.min(size - 1 - x, size - 1 - z));
                if (edge < bankDamping.length) value *= bankDamping[edge];
                next[i] = Math.max(-0.3F, Math.min(0.3F, value)) * HEIGHT_DECAY;
                float motion = Math.abs(next[i]) + Math.abs(next[i] - h);
                max = Math.max(max, motion);
                if (motion > STILL) include(active, x, z, x, z);
            }
        }
        float[] spare = previous;
        previous = height;
        // Decay both time levels equally so settled depressions cannot leave a permanent offset.
        for (int z = minZ; z <= maxZ; z++) {
            for (int i = z * size + minX; i <= z * size + maxX; i++) previous[i] *= HEIGHT_DECAY;
        }
        height = next;
        next = spare;
        energy = max;
        include(tickChanged, minX, minZ, maxX, maxZ);
        include(dirty, minX, minZ, maxX, maxZ);
    }

    private float neighbor(int center, int neighbor) {
        // Absorb at banks and level changes instead of carrying waves across dry blocks or stacked pools.
        return surface[neighbor] >= 0 && Math.abs(surface[neighbor] - surface[center]) < 0.25F ? height[neighbor] : 0;
    }

    @Override
    public boolean isActive() {
        return energy > 0.00002F;
    }

    // Both tick states contribute to the interpolated slope. Allow a texel for the
    // derivative and another for bilinear filtering on each side of the stepped area.
    @Override
    public float sampleMinX() {
        return (tickChanged[0] - 2.0F) / size;
    }

    @Override
    public float sampleMinZ() {
        return (tickChanged[1] - 2.0F) / size;
    }

    @Override
    public float sampleMaxX() {
        return (tickChanged[2] + 3.0F) / size;
    }

    @Override
    public float sampleMaxZ() {
        return (tickChanged[3] + 3.0F) / size;
    }

    public float heightAt(int x, int z) {
        return height[z * size + x];
    }

    /**
     * Packs the texels changed since the last call as half floats: current and previous-tick height, surface height
     * and a wet mask. Returns false when nothing changed; otherwise region holds x, z, width and height.
     */
    public boolean writeTexture(ShortBuffer data, int[] region) {
        if (isEmpty(dirty)) return false;
        region[0] = dirty[0];
        region[1] = dirty[1];
        region[2] = dirty[2] - dirty[0] + 1;
        region[3] = dirty[3] - dirty[1] + 1;
        data.clear();
        for (int z = dirty[1]; z <= dirty[3]; z++) {
            for (int i = z * size + dirty[0]; i <= z * size + dirty[2]; i++) {
                data.put(toHalf(height[i]))
                    .put(toHalf(tickPrevious[i]))
                    .put(toHalf(Math.max(0, surface[i])))
                    .put(surface[i] < 0 ? 0 : HALF_ONE);
            }
        }
        data.flip();
        clear(dirty);
        return true;
    }

    /** The next upload sends the whole field, after the texture was recreated. */
    public void markAllDirty() {
        include(dirty, 0, 0, size - 1, size - 1);
    }

    private static final short HALF_ONE = 0x3C00;

    /** IEEE half precision, rounded to nearest. The GPU stores the field as half floats in any case. */
    static short toHalf(float value) {
        int bits = Float.floatToIntBits(value);
        int sign = bits >>> 16 & 0x8000;
        int exponent = (bits >>> 23 & 0xFF) - 112;
        int mantissa = bits & 0x7FFFFF;
        if (exponent <= 0) {
            if (exponent < -10) return (short) sign;
            mantissa |= 0x800000;
            int shift = 14 - exponent;
            int half = mantissa >> shift;
            if ((mantissa >> shift - 1 & 1) != 0) half++;
            return (short) (sign | half);
        }
        if (exponent >= 31) return (short) (sign | 0x7C00);
        int half = sign | exponent << 10 | mantissa >> 13;
        if ((mantissa & 0x1000) != 0) half++;
        return (short) half;
    }

    private static boolean isEmpty(int[] box) {
        return box[2] < box[0];
    }

    private static void clear(int[] box) {
        box[0] = box[1] = Integer.MAX_VALUE;
        box[2] = box[3] = Integer.MIN_VALUE;
    }

    private static void include(int[] box, int minX, int minZ, int maxX, int maxZ) {
        box[0] = Math.min(box[0], minX);
        box[1] = Math.min(box[1], minZ);
        box[2] = Math.max(box[2], maxX);
        box[3] = Math.max(box[3], maxZ);
    }
}
