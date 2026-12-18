package industries.angelic.anextratouch.handlers.client.effects;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import net.minecraft.client.renderer.Tessellator;

import org.junit.Test;

public class SimulatedSplashTest {

    private static SimulatedSplash splash(float width) {
        return new SimulatedSplash(null, 0, 0, 0, width, 0.8F, new float[] { 0.2F, 0.3F, 0.8F });
    }

    private static final class VertexCounter extends Tessellator {

        int vertices;

        @Override
        public void addVertexWithUV(double x, double y, double z, double u, double v) {
            vertices++;
        }

        int quads(SimulatedSplash splash, double distance) {
            vertices = 0;
            splash.render(this, 0, 0, distance, 0.5F, false);
            assertEquals(0, vertices % 4);
            return vertices / 4;
        }
    }

    @Test
    public void distantCrownsUseLessGeometryAndKeepTheirDetailWhileTheCameraMoves() {
        VertexCounter counter = new VertexCounter();
        SimulatedSplash near = splash(0.6F);
        SimulatedSplash far = splash(0.6F);
        for (int i = 0; i < 4; i++) {
            near.tick();
            far.tick();
        }
        int full = counter.quads(near, 3);
        int reduced = counter.quads(far, 24);
        assertTrue(reduced > 0 && reduced < full * 0.6F);
        assertEquals(full, counter.quads(near, 24));
        assertEquals(reduced, counter.quads(far, 3));
    }

    @Test
    public void overlappingCrownAndJetStayWithinTheForgeBatchBudget() {
        VertexCounter counter = new VertexCounter();
        SimulatedSplash splash = splash(0.6F);
        for (int i = 0; i < 6; i++) splash.tick();
        int quads = counter.quads(splash, 3);
        assertTrue(quads > 0 && quads <= SimulatedSplash.MAX_QUADS);
        assertTrue(SimulatedSplash.BATCH_SIZE >= 1);
        assertTrue(SimulatedSplash.MAX_QUADS * SimulatedSplash.BATCH_SIZE * 4 * 8 < 131072);
    }

    @Test
    public void dropsMoveBetweenTicksAndContinueAcrossTheBoundary() {
        SimulatedSplash splash = splash(0.6F);
        assertTrue(splash.tick());
        assertEquals(0, splash.time(0), 0);
        float previous = 0;
        for (int frame = 1; frame <= 8; frame++) {
            float height = SimulatedSplash.flight(splash.time(frame / 8.0F), 0.3F);
            assertTrue(height > previous);
            previous = height;
        }
        assertTrue(splash.tick());
        assertEquals(previous, SimulatedSplash.flight(splash.time(0), 0.3F), 0);
    }

    @Test
    public void dropsReturnToTheSurfaceBeforeTheLastRippleFades() {
        assertEquals(0, SimulatedSplash.flight(-1, 0.45F), 0);
        assertTrue(SimulatedSplash.flight(7, 0.45F) > SimulatedSplash.flight(10, 0.45F));
        assertEquals(0, SimulatedSplash.flight(14, 0.45F), 0);
        for (float width : new float[] { 0.1F, 0.6F, 3 }) {
            SimulatedSplash splash = splash(width);
            int ticks = 0;
            while (splash.tick()) assertTrue(++ticks < 36);
            assertTrue(splash.time(0) >= 24);
        }
    }

    @Test
    public void reboundCollapsesWhileTheSprayIsStillRising() {
        assertEquals(0, SimulatedSplash.rebound(-1), 0);
        assertEquals(0, SimulatedSplash.rebound(0), 0);
        float crest = SimulatedSplash.rebound(2);
        assertTrue(crest > 0.25F && crest < 0.4F);
        assertTrue(SimulatedSplash.rebound(5) < crest * 0.35F);
        assertTrue(SimulatedSplash.flight(5, 0.35F) > SimulatedSplash.flight(2, 0.35F));
        assertEquals(0, SimulatedSplash.rebound(8), 0);
    }

    @Test
    public void jetFadesInsideItButRemainsVisibleFromAboveAndBehind() {
        SimulatedSplash splash = splash(0.6F);
        assertEquals(0, splash.jetVisibility(0, 0.7, 0), 0);
        assertEquals(0.25F, splash.jetVisibility(0.3, 0.7, 0), 1.0E-5F);
        assertEquals(1, splash.jetVisibility(0, 2, 0), 0);
        assertEquals(1, splash.jetVisibility(0, 0.7, -4), 0);
    }

    @Test
    public void widerAndFasterEntriesSplashBigger() {
        assertTrue(SimulatedSplash.scale(0.6F, 0.6F) > SimulatedSplash.scale(0.3F, 0.6F));
        assertTrue(SimulatedSplash.scale(0.6F, 0.8F) > SimulatedSplash.scale(0.6F, 0.2F));
        assertEquals(SimulatedSplash.scale(0.6F, 0.8F), SimulatedSplash.scale(0.6F, 2.0F), 1.0E-6F);
        assertEquals(SimulatedSplash.scale(0.01F, 0.8F), SimulatedSplash.scale(0.16F, 0.8F), 1.0E-6F);
        assertTrue(SimulatedSplash.scale(10.0F, 2.0F) <= 2.0F);
    }
}
