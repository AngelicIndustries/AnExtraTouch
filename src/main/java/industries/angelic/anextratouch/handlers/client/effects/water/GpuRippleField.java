package industries.angelic.anextratouch.handlers.client.effects.water;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.Arrays;

/** CPU inputs for the compute shader. No wave heights ever come back from the GPU. */
public final class GpuRippleField extends WakeField {

    // At most one stroke and three trail samples for each of 32 emitters.
    private static final int MAX_PULSES = 32 * 4;
    private static final int COLUMNS = WIDTH * WIDTH;
    // Allow the trail to dissipate without reading back the maximum height.
    private static final int DECAY_TICKS = 400;
    private final float[] levels = new float[COLUMNS];
    private final float[] scratch = new float[COLUMNS];
    private final FloatBuffer inputs = ByteBuffer.allocateDirect((COLUMNS + MAX_PULSES * 8) * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer();
    private int remaining, pulses, dx, dz;
    private float minX, minZ, maxX, maxZ;
    private WakeCompute compute;

    public GpuRippleField(int density, int x, int z) {
        super(density, x, z);
        Arrays.fill(levels, -1);
    }

    @Override
    public void moveTo(int x, int z) {
        int ox = x - originX, oz = z - originZ;
        if (ox == 0 && oz == 0) return;
        originX = x;
        originZ = z;
        Arrays.fill(scratch, -1);
        if (Math.abs(ox) < WIDTH && Math.abs(oz) < WIDTH) {
            int start = Math.max(0, -ox);
            for (int row = Math.max(0, -oz); row < Math.min(WIDTH, WIDTH - oz); row++) {
                System.arraycopy(
                    levels,
                    (row + oz) * WIDTH + start + ox,
                    scratch,
                    row * WIDTH + start,
                    WIDTH - Math.abs(ox));
            }
        }
        System.arraycopy(scratch, 0, levels, 0, COLUMNS);
        dx += ox * samplesPerBlock;
        dz += oz * samplesPerBlock;
        minX = Math.max(0, minX - ox);
        minZ = Math.max(0, minZ - oz);
        maxX = Math.min(WIDTH, maxX - ox);
        maxZ = Math.min(WIDTH, maxZ - oz);
        if (minX >= maxX || minZ >= maxZ) remaining = 0;
    }

    @Override
    public void setWater(int blockX, int blockZ, float y) {
        int x = blockX - originX, z = blockZ - originZ;
        if (x >= 0 && x < WIDTH && z >= 0 && z < WIDTH) levels[z * WIDTH + x] = y;
    }

    @Override
    public float waterAt(int blockX, int blockZ) {
        int x = blockX - originX, z = blockZ - originZ;
        return x < 0 || x >= WIDTH || z < 0 || z >= WIDTH ? -1 : levels[z * WIDTH + x];
    }

    @Override
    public void beginTick() {
        inputs.clear();
        inputs.position(COLUMNS);
        pulses = 0;
        if (remaining == 0) {
            // Reading outside the old field clears it, including uninitialized GPU storage.
            dx = dz = size;
            minX = minZ = WIDTH;
            maxX = maxZ = 0;
        }
    }

    @Override
    void applyPulse(float x0, float z0, float y, float extent, float inverse, float forwardX, float forwardZ,
        float bias, float push, float pulse) {
        if (pulses == MAX_PULSES) return;
        inputs.put(x0)
            .put(z0)
            .put(y)
            .put(inverse);
        inputs.put(forwardX)
            .put(forwardZ)
            .put(bias * push)
            .put(push + pulse);
        pulses++;
        minX = Math.min(minX, x0 - extent);
        minZ = Math.min(minZ, z0 - extent);
        maxX = Math.max(maxX, x0 + extent);
        maxZ = Math.max(maxZ, z0 + extent);
    }

    FloatBuffer packInputs() {
        inputs.flip();
        inputs.put(levels);
        inputs.rewind();
        return inputs;
    }

    @Override
    public void advance() {
        if (pulses > 0) remaining = DECAY_TICKS;
        else if (remaining > 0) remaining--;
        if (remaining == 0) return;
        if (compute == null) compute = new WakeCompute(size, inputs.capacity());
        compute.dispatch(packInputs(), samplesPerBlock, pulses, dx, dz);
        pulses = 0;
        dx = dz = 0;
        // Conservative propagation bounds for the water shader, in blocks.
        float spread = (float) STEPS_PER_TICK / samplesPerBlock;
        minX = Math.max(0, minX - spread);
        minZ = Math.max(0, minZ - spread);
        maxX = Math.min(WIDTH, maxX + spread);
        maxZ = Math.min(WIDTH, maxZ + spread);
    }

    public int texture() {
        return compute == null ? 0 : compute.texture;
    }

    public void close() {
        if (compute != null) compute.close();
        compute = null;
    }

    @Override
    public boolean isActive() {
        return remaining > 0 || pulses > 0;
    }

    @Override
    public float sampleMinX() {
        return minX / WIDTH - 2.0F / size;
    }

    @Override
    public float sampleMinZ() {
        return minZ / WIDTH - 2.0F / size;
    }

    @Override
    public float sampleMaxX() {
        return maxX / WIDTH + 2.0F / size;
    }

    @Override
    public float sampleMaxZ() {
        return maxZ / WIDTH + 2.0F / size;
    }
}
