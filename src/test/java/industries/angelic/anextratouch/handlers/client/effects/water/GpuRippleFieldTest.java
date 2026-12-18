package industries.angelic.anextratouch.handlers.client.effects.water;

import static org.junit.Assert.*;

import java.nio.FloatBuffer;

import org.junit.Test;

public class GpuRippleFieldTest {

    @Test
    public void scrollingAndTeleportingKeepTheSameWaterMaskAsTheCpu() {
        WakeField cpu = new RippleField(4, 0, 0);
        GpuRippleField gpu = new GpuRippleField(4, 0, 0);
        for (int[] offset : new int[][] { { 0, 0 }, { 2, -1 }, { -4, 5 }, { 42, 2 } }) {
            cpu.moveTo(offset[0], offset[1]);
            gpu.moveTo(offset[0], offset[1]);
            for (int z = -1; z <= 32; z++) {
                for (int x = -1; x <= 32; x++) {
                    int wx = offset[0] + x, wz = offset[1] + z;
                    assertEquals(cpu.waterAt(wx, wz), gpu.waterAt(wx, wz), 0);
                    float level = x + z * 2 + 10.875F;
                    cpu.setWater(wx, wz, level);
                    gpu.setWater(wx, wz, level);
                }
            }
        }
    }

    @Test
    public void calmFieldsNeedNoGpuAndInvalidBobsStayIdle() {
        GpuRippleField gpu = new GpuRippleField(16, 0, 0);
        gpu.beginTick();
        gpu.disturb(8, 8, 7, 0, 0, 0, 0.4F);
        gpu.swimStroke(8, 8, 7, Double.NaN, 0.4F);
        assertFalse(gpu.isActive());
        gpu.advance();
        assertEquals(0, gpu.texture());
        gpu.close();
    }

    @Test
    public void std430InputsHaveOneLevelPerBlockAndTwoVectorsPerPulse() {
        for (int density : new int[] { 4, 7, 16 }) {
            GpuRippleField gpu = new GpuRippleField(density, -12, -3);
            gpu.beginTick();
            gpu.setWater(-6, 1, 63.875F);
            gpu.disturb(-5.5, 1.5, 63.875F, 3, 4, 0, 0.65F);
            gpu.swimStroke(-5.5, 1.5, 63.875F, 0.05, 0.4F);
            assertTrue(gpu.isActive());
            FloatBuffer data = gpu.packInputs();
            assertEquals(1024 + 16, data.remaining());
            assertEquals(-1, data.get(0), 0);
            assertEquals(63.875F, data.get(4 * 32 + 6), 0);
            assertEquals(6.5F, data.get(1024), 0);
            assertEquals(4.5F, data.get(1025), 0);
            assertEquals(63.875F, data.get(1026), 0);
            assertEquals(0.6F, data.get(1028), 0.00001F);
            assertEquals(0.8F, data.get(1029), 0.00001F);
            assertTrue(data.get(1030) > 0 && data.get(1031) > 0);
            assertEquals(0, data.get(1038), 0);
            assertTrue(data.get(1039) > 0);
            gpu.beginTick();
            for (int i = 0; i < 32 * 4; i++) gpu.disturb(-5.5, 1.5, 63.875F, 1, 1, 0, 0.65F);
            assertEquals(
                8192,
                gpu.packInputs()
                    .remaining() * 4);
        }
    }
}
