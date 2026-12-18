package industries.angelic.anextratouch.handlers.client.effects.water;

/** World coordinates, time step and pressure pulses shared by both wake solvers. */
public abstract class WakeField {

    public static final int WIDTH = 32;
    public static final int STEPS_PER_TICK = 2;
    static final float STEP = 1.0F / (20 * STEPS_PER_TICK);
    // The damping and inputs were tuned at 60 steps a second. Scale them to keep the same behavior per second.
    static final float STEP_SCALE = 60.0F * STEP;
    static final float WAVE_SPEED = 1.50F;
    public static final int STROKE_INTERVAL = (int) Math.ceil(20 / WAVE_SPEED);
    static final float VELOCITY_KEEP = (float) Math.pow(0.991D, STEP_SCALE);
    static final float HEIGHT_DECAY = (float) Math.pow(0.995D, STEP_SCALE);
    public final int size;
    public final int samplesPerBlock;
    public int originX;
    public int originZ;

    WakeField(int density, int x, int z) {
        samplesPerBlock = Math.max(4, Math.min(16, density));
        size = WIDTH * samplesPerBlock;
        originX = x;
        originZ = z;
    }

    public abstract void moveTo(int x, int z);

    public abstract void setWater(int blockX, int blockZ, float y);

    public abstract float waterAt(int blockX, int blockZ);

    public abstract void beginTick();

    public abstract void advance();

    public abstract boolean isActive();

    public abstract float sampleMinX();

    public abstract float sampleMinZ();

    public abstract float sampleMaxX();

    public abstract float sampleMaxZ();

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
        if (drive == 0 && impact == 0 && stroke == 0) return;
        // A compact pressure pulse. Broad strokes survive even at four samples per block.
        float extent = radius * (stroke > 0 ? 2.25F : 1.85F);
        float inverse = 1 / extent;
        float forwardX = speed > 0 ? vx / speed : 0;
        float forwardZ = speed > 0 ? vz / speed : 0;
        float bias = Math.min(0.55F, speed * 0.09F);
        float push = 0.0045F * drive * STEP_SCALE * Math.min(1, 0.32F / radius);
        float pulse = (0.0042F * stroke + 0.004F * Math.min(impact, 8)) * STEP_SCALE;
        applyPulse(x0, z0, y, extent, inverse, forwardX, forwardZ, bias, push, pulse);
    }

    abstract void applyPulse(float x0, float z0, float y, float extent, float inverse, float forwardX, float forwardZ,
        float bias, float push, float pulse);
}
