package industries.angelic.anextratouch.handlers.client.effects.water;

import java.nio.ShortBuffer;
import java.util.Arrays;

/**
 * Bounded, world-aligned height field. All distances are in blocks, time in seconds. Steps only the region that
 * moves, and uploads only the texels that changed.
 */
public final class RippleField {

    public static final int WIDTH = 32;
    public static final int STEPS_PER_TICK = 2;
    private static final float STEP = 1.0F / (20 * STEPS_PER_TICK);
    // The damping and inputs were tuned at 60 steps a second. Scale them to keep the same behavior per second.
    private static final float STEP_SCALE = 60.0F * STEP;
    private static final float WAVE_SPEED = 1.2F;
    private static final float VELOCITY_KEEP = (float) Math.pow(0.995D, STEP_SCALE);
    private static final float HEIGHT_DECAY = (float) Math.pow(0.996D, STEP_SCALE);
    // Below this, a cell no longer keeps the stepped region around it.
    private static final float STILL = 0.000001F;
    public final int size;
    public final int samplesPerBlock;
    public int originX;
    public int originZ;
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
        samplesPerBlock = Math.max(4, Math.min(16, density));
        size = WIDTH * samplesPerBlock;
        originX = x;
        originZ = z;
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

    public float waterAt(int blockX, int blockZ) {
        int x = (blockX - originX) * samplesPerBlock;
        int z = (blockZ - originZ) * samplesPerBlock;
        return x < 0 || z < 0 || x >= size || z >= size ? -1 : surface[z * size + x];
    }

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

    /** A moving depression and displaced rim, plus a downward impact on entry. */
    public void disturb(double worldX, double worldZ, float y, float vx, float vz, float impact, float radius) {
        disturb(worldX, worldZ, y, vx, vz, impact, radius, 0);
    }

    /** One outgoing ripple per detected upward swimming stroke, including swimming in place. */
    public void swimStroke(double worldX, double worldZ, float y, double riseSpeed, float radius) {
        if (!(riseSpeed > 0) || !Double.isFinite(riseSpeed)) return;
        // Remote smoothing can spread a stroke across several ticks. Keep slow, real bobs visible.
        float stroke = (float) Math.max(5, Math.min(8, riseSpeed * 100));
        disturb(worldX, worldZ, y, 0, 0, 0, radius, stroke);
    }

    private void disturb(double worldX, double worldZ, float y, float vx, float vz, float impact, float radius,
        float stroke) {
        float x0 = (float) (worldX - originX), z0 = (float) (worldZ - originZ);
        float speed = (float) Math.sqrt(vx * vx + vz * vz);
        float drive = Math.min(speed / 3, 1.5F);
        float extent = radius * 3;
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
                float d = (float) Math.sqrt(dx * dx + dz * dz) / radius;
                float dip = (float) Math.exp(-d * d * 2);
                float rim = (float) Math.exp(-(d - 1.25F) * (d - 1.25F) * 9);
                float front = speed < 0.01F ? 0 : (dx * vx + dz * vz) / (speed * (radius * d + 0.01F));
                // Balance the integrated rim against the depression. A net positive input
                // builds a broad mound instead of retaining contrast in the departing crests.
                float impulse = (0.0030F * drive * (rim * 0.34F * (1.0F + 0.4F * front) - dip)
                    + 0.0030F * stroke * (rim * 0.34F - dip)
                    - 0.003F * Math.min(impact, 8) * dip) * STEP_SCALE;
                // Velocity impulse: resolution-independent acceleration at a fixed simulation step.
                previous[i] -= impulse;
                energy = Math.max(energy, Math.abs(impulse));
            }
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

    public boolean isActive() {
        return energy > 0.00002F;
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
